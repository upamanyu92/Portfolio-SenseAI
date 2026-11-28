import logging
import os
import re
import json
from typing import Any, Dict

import httpx

from app.metrics import (
    MAX_FLAGS,
    PortfolioMetrics,
    compute_metrics,
    metrics_payload,
    prompt_facts,
    risk_flags,
    verification_notes,
)

logger = logging.getLogger(__name__)

PAN_CARD_PATTERN = re.compile(r"\b[A-Z]{5}[0-9]{4}[A-Z]\b")
PHONE_OR_ID_PATTERN = re.compile(r"\b\d{10,12}\b")
TICKER_PATTERN = re.compile(r"\b[A-Z]{2,10}\b")
# Fields the model must return. Tickers, data_verifier, rule-based risk flags and every
# figure are added deterministically by _finalize() from app.metrics, never by the model.
REQUIRED_ANALYSIS_KEYS = {
    "sentiment_score",
    "confidence_score",
    "logic_breakdown",
    "suggested_move",
}


def sanitize_data(text: str) -> str:
    text = PAN_CARD_PATTERN.sub("[PAN_REDACTED]", text)
    text = PHONE_OR_ID_PATTERN.sub("[ID_REDACTED]", text)
    return text


def _fallback_analysis(sanitized_text: str) -> Dict[str, Any]:
    tickers = sorted(
        {
            ticker
            for ticker in TICKER_PATTERN.findall(sanitized_text)
            if ticker not in {"PAN", "REDACTED", "ID"}
        }
    )
    confidence = min(100, 40 + len(tickers) * 12)
    sentiment = 55 if tickers else 50

    return {
        "provider": "fallback",
        "tickers": tickers,
        "sentiment_score": sentiment,
        "confidence_score": confidence,
        "logic_breakdown": (
            "Offline estimate: detected possible ticker symbols in the uploaded "
            "statement and applied a fixed baseline sentiment. No AI model, news "
            "or market data was used."
        ),
        "data_verifier": [],
        "suggested_move": "Review sector concentration and rebalance into diversified ETFs.",
        "portfolio_diagnosis": None,
        "risk_flags": ["Offline fallback mode — no AI model assessed this portfolio"],
        "top_actions": [],
    }


def _is_valid_analysis(analysis: Any) -> bool:
    return isinstance(analysis, dict) and REQUIRED_ANALYSIS_KEYS.issubset(analysis.keys())


_THINK_BLOCK = re.compile(r"<think>.*?</think>", re.DOTALL | re.IGNORECASE)


_TRAILING_COMMA = re.compile(r",\s*([}\]])")

# Names small models sometimes use instead of the requested keys.
_KEY_ALIASES = {
    "sentiment": "sentiment_score",
    "confidence": "confidence_score",
    "reasoning": "logic_breakdown",
    "logic": "logic_breakdown",
    "suggestion": "suggested_move",
    "suggested_action": "suggested_move",
    "diagnosis": "portfolio_diagnosis",
    "actions": "top_actions",
}


def _apply_aliases(obj: Any) -> Any:
    if isinstance(obj, dict):
        for alias, key in _KEY_ALIASES.items():
            if alias in obj and key not in obj:
                obj[key] = obj.pop(alias)
    return obj


def _parse_json_from_text_block(text: str) -> Any:
    # Reasoning models may inline their chain of thought; it can contain braces.
    text = _THINK_BLOCK.sub("", text or "").strip()
    if not text:
        return None

    for candidate in (text, _TRAILING_COMMA.sub(r"\1", text)):
        try:
            return _apply_aliases(json.loads(candidate))
        except json.JSONDecodeError:
            pass

    # Wrapped in prose or code fences, possibly followed by more text containing braces:
    # decode the first complete JSON object, tolerating trailing commas.
    decoder = json.JSONDecoder()
    for source in (text, _TRAILING_COMMA.sub(r"\1", text)):
        start = source.find("{")
        while start != -1:
            try:
                obj, _ = decoder.raw_decode(source, start)
                if isinstance(obj, dict):
                    return _apply_aliases(obj)
            except json.JSONDecodeError:
                pass
            start = source.find("{", start + 1)
    return None


def _describe_reply(data: Any) -> str:
    """Why a provider reply was unusable, without logging its content (it may hold portfolio data)."""
    if not isinstance(data, dict):
        return f"reply type {type(data).__name__}"
    choices = data.get("choices")
    if isinstance(choices, list) and choices and isinstance(choices[0], dict):
        message = choices[0].get("message") or {}
        content = message.get("content")
        text = content if isinstance(content, str) else ""
        parsed = _parse_json_from_text_block(text)
        detail = "no JSON object" if not isinstance(parsed, dict) else (
            "missing keys " + ",".join(sorted(REQUIRED_ANALYSIS_KEYS - parsed.keys()))
        )
        return (
            f"finish_reason={choices[0].get('finish_reason')} content_chars={len(text)} "
            f"reasoning_chars={len(message.get('reasoning_content') or '')} {detail}"
        )
    return "keys " + ",".join(sorted(map(str, data.keys())))[:200]


def _extract_analysis_payload(data: Any) -> Dict[str, Any] | None:
    if not isinstance(data, dict):
        return None

    # Legacy/compatible cloud shape.
    analysis = data.get("analysis")
    if _is_valid_analysis(analysis):
        return analysis

    # OpenAI-compatible /chat/completions (NVIDIA NIM, OpenAI, Groq, OpenRouter, ...).
    # Only message.content is used; reasoning_content (model "thinking") is ignored.
    choices = data.get("choices")
    if isinstance(choices, list) and choices and isinstance(choices[0], dict):
        message = choices[0].get("message") or {}
        text = message.get("content")
        if isinstance(text, list):  # content parts
            text = "".join(part.get("text", "") for part in text if isinstance(part, dict))
        parsed = _parse_json_from_text_block(text if isinstance(text, str) else "")
        if isinstance(parsed, dict):
            if _is_valid_analysis(parsed):
                return parsed
            nested = parsed.get("analysis")
            if _is_valid_analysis(nested):
                return nested

    # Anthropic /v1/messages text blocks.
    content = data.get("content")
    if isinstance(content, list):
        for block in content:
            if not isinstance(block, dict) or block.get("type") != "text":
                continue
            parsed = _parse_json_from_text_block(block.get("text", ""))
            if isinstance(parsed, dict):
                if _is_valid_analysis(parsed):
                    return parsed
                nested = parsed.get("analysis")
                if _is_valid_analysis(nested):
                    return nested

    return None


def _is_openai_chat_endpoint(endpoint: str) -> bool:
    """OpenAI-compatible chat API: a .../chat/completions URL or an SDK-style .../v1 base URL."""
    path = endpoint.split("?", 1)[0].rstrip("/")
    return path.endswith("/chat/completions") or path.endswith("/v1")


def _openai_chat_url(endpoint: str) -> str:
    path = endpoint.rstrip("/")
    return path if path.endswith("/chat/completions") else f"{path}/chat/completions"


def _env_flag(name: str) -> bool | None:
    raw = os.getenv(name)
    if raw is None or raw.strip() == "":
        return None
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def _is_ollama_endpoint(endpoint: str) -> bool:
    return "11434" in endpoint or "ollama" in endpoint.lower()


def _extract_ollama_text(data: Any) -> str | None:
    """Extract the generated text from an Ollama /api/generate response."""
    if isinstance(data, dict):
        # /api/generate: {"response": "...", "done": true}
        if "response" in data:
            return str(data["response"])
        # /api/chat: {"message": {"role": "assistant", "content": "..."}}
        msg = data.get("message")
        if isinstance(msg, dict) and "content" in msg:
            return str(msg["content"])
    return None


def _compact_text_for_prompt(text: str, max_chars: int = 3500) -> str:
    """Deduplicate noisy extracted lines before sending to the LLM."""
    lines = [ln.strip() for ln in (text or "").splitlines() if ln.strip()]
    seen: set[str] = set()
    unique_lines: list[str] = []

    for line in lines:
        key = re.sub(r"\s+", " ", line.lower())
        if key in seen:
            continue
        seen.add(key)
        unique_lines.append(re.sub(r"\s+", " ", line))

    compact = "\n".join(unique_lines)
    return compact[:max_chars]


def _build_compact_analysis_input(sanitized_text: str, metrics: PortfolioMetrics, source_count: int) -> str:
    parts = [
        f"sources={source_count}",
        "PORTFOLIO FACTS (computed by the app; exact; do not recompute or restate differently):\n"
        + prompt_facts(metrics),
    ]
    text_blob = _compact_text_for_prompt(sanitized_text)
    if text_blob:
        parts.append("text_excerpt:\n" + text_blob)
    return "\n\n".join(parts)


# Figures the model writes anyway (percentages, rupee amounts) are removed: every number the
# user sees comes from app.metrics.
_NUMERIC_CLAIM = re.compile(
    r"(?:\s*\b(?:at|of|by|about|around|nearly|over|under|roughly|approximately)\s+)?"
    r"[+\-\u2212]?\s?(?:(?:₹|\bRs\.?|\bINR)\s?\d[\d,]*(?:\.\d+)?(?:\s?(?:lakhs?|crores?|cr|k)\b)?|\d+(?:\.\d+)?\s?%)",
    re.IGNORECASE,
)


def _strip_figures(text: Any) -> str:
    if not isinstance(text, str):
        return ""
    out = _NUMERIC_CLAIM.sub("", text)
    out = re.sub(r"\(\s*[,;]?\s*\)", "", out)
    out = re.sub(r"\s+([,.;:])", r"\1", out)
    return re.sub(r"\s{2,}", " ", out).strip()


def _score(value: Any) -> int | None:
    try:
        return max(0, min(100, int(round(float(value)))))
    except (TypeError, ValueError):
        return None


def _finalize(analysis: Dict[str, Any], metrics: PortfolioMetrics, redactions: int, source_count: int) -> Dict[str, Any]:
    """Merge the model's judgement with deterministic facts. The model decides; code counts."""
    out = dict(analysis)
    out.setdefault("provider", "cloud")
    for key in ("sentiment_score", "confidence_score"):
        out[key] = _score(out.get(key))
        if out[key] is None:
            out[key] = 50
    for key in ("logic_breakdown", "suggested_move", "portfolio_diagnosis"):
        if out.get(key) is not None:
            out[key] = _strip_figures(out[key])

    rule_flags = risk_flags(metrics)
    seen = {f.lower() for f in rule_flags}
    model_flags = []
    for flag in out.get("risk_flags") or []:
        cleaned = _strip_figures(flag)
        if cleaned and cleaned.lower() not in seen:
            seen.add(cleaned.lower())
            model_flags.append(cleaned)
    out["risk_flags"] = (rule_flags + model_flags)[: MAX_FLAGS + 1]

    actions = []
    for item in out.get("top_actions") or []:
        if not isinstance(item, dict) or not str(item.get("ticker") or "").strip():
            continue
        action = str(item.get("action") or "HOLD").strip().upper()
        priority = str(item.get("priority") or "medium").strip().lower()
        reason = _strip_figures(item.get("reason"))
        ticker = str(item["ticker"]).strip()
        holding = metrics.find(ticker)
        if holding:
            ticker = holding.name
            reason = f"{reason} — {holding.facts()}" if reason else holding.facts()
        actions.append({
            "ticker": ticker,
            "action": action if action in {"BUY", "SELL", "HOLD"} else "HOLD",
            "reason": reason,
            "priority": priority if priority in {"high", "medium", "low"} else "medium",
        })
    out["top_actions"] = actions[:6]

    if metrics.holdings:
        out["tickers"] = [h.name for h in metrics.holdings[:8]]
    else:
        out["tickers"] = [t for t in (out.get("tickers") or []) if isinstance(t, str)][:8]
    out["data_verifier"] = verification_notes(metrics, source_count, redactions)
    out["metrics"] = metrics_payload(metrics)
    return out


async def get_portfolio_analysis(
    sanitized_text: str,
    holdings: list[dict[str, Any]] | None = None,
    source_count: int = 1,
) -> Dict[str, Any]:
    source_count = max(1, source_count)
    metrics = compute_metrics(holdings or [])
    redactions = sanitized_text.count("[PAN_REDACTED]") + sanitized_text.count("[ID_REDACTED]")

    def finalize(analysis: Dict[str, Any]) -> Dict[str, Any]:
        return _finalize(analysis, metrics, redactions, source_count)

    endpoint = os.getenv("CLOUD_LLM_ENDPOINT")
    api_key = os.getenv("CLOUD_LLM_API_KEY")
    anthropic_api_key = os.getenv("ANTHROPIC_API_KEY")

    use_anthropic = bool(anthropic_api_key and (not endpoint or "anthropic.com" in endpoint))
    use_ollama = bool(endpoint and _is_ollama_endpoint(endpoint))
    use_openai_chat = bool(
        endpoint and not use_anthropic and not use_ollama and _is_openai_chat_endpoint(endpoint)
    )
    if use_openai_chat:
        endpoint = _openai_chat_url(endpoint)

    if use_anthropic:
        endpoint = endpoint or "https://api.anthropic.com/v1/messages"
        model = os.getenv("CLOUD_LLM_MODEL", "claude-3-5-sonnet-latest")
    elif use_ollama:
        model = os.getenv("CLOUD_LLM_MODEL", "gemma3:4b")
    else:
        model = os.getenv("CLOUD_LLM_MODEL", "gemini-1.5-flash")

    if not endpoint or (not api_key and not anthropic_api_key and not use_ollama):
        return finalize(_fallback_analysis(sanitized_text))

    compact_input = _build_compact_analysis_input(sanitized_text, metrics, source_count)

    json_instruction = (
        "Return ONLY valid JSON with keys: "
        "sentiment_score (0-100 int: your outlook on these holdings), "
        "confidence_score (0-100 int: how sure you are given the data), "
        "logic_breakdown (<=70 words), suggested_move (one short sentence), "
        "portfolio_diagnosis (<=30 words), "
        "risk_flags (array, max 3, qualitative risks NOT already in the rule-based flags), "
        "top_actions (array, max 6, objects with ticker (a holding name exactly as listed, or a generic "
        "instrument type for new buys), action BUY/SELL/HOLD, reason <=12 words, priority high/medium/low)."
    )

    prompt = (
        "You are a portfolio analyst. Your job is judgement: interpret the facts, weigh risks and decide "
        "actions. Every figure in PORTFOLIO FACTS was computed by the app and is exact. Do not calculate, "
        "estimate or write any numbers, percentages or rupee amounts in your text; the app attaches exact "
        "figures to your answer. Refer to holdings by name. Use only the provided data. You have no access "
        "to news, live prices or market data, so never claim to have used them. If uncertain, lower "
        "confidence_score. Focus on concentration risk, loss control, and high-probability improvements.\n\n"
        f"DATA:\n{compact_input}\n\n{json_instruction}"
    )

    if use_ollama:
        payload = {
            "model": model,
            "prompt": prompt,
            "stream": False,
            "format": "json",
        }
        headers = {"content-type": "application/json"}
    elif use_anthropic:
        payload = {
            "model": model,
            "max_tokens": 450,
            "messages": [{"role": "user", "content": prompt}],
        }
        headers = {
            "x-api-key": anthropic_api_key,
            "anthropic-version": "2023-06-01",
            "content-type": "application/json",
        }
    elif use_openai_chat:
        max_tokens = int(os.getenv("CLOUD_LLM_MAX_TOKENS", "1500"))
        payload = {
            "model": model,
            "messages": [
                {"role": "system", "content": "You are a careful portfolio analyst. Reply with JSON only."},
                {"role": "user", "content": prompt},
            ],
            "temperature": float(os.getenv("CLOUD_LLM_TEMPERATURE", "0.2")),
            "top_p": 0.95,
            "max_tokens": max_tokens,
            "stream": False,
        }
        # Reasoning toggle for models that support it (e.g. NVIDIA Nemotron). Only sent when
        # configured, because strict OpenAI-compatible servers reject unknown fields.
        thinking = _env_flag("CLOUD_LLM_ENABLE_THINKING")
        if thinking is not None:
            payload["chat_template_kwargs"] = {"enable_thinking": thinking}
            if thinking:
                budget = int(os.getenv("CLOUD_LLM_REASONING_BUDGET", "4096"))
                payload["reasoning_budget"] = budget
                payload["max_tokens"] = max_tokens + budget
        headers = {"Authorization": f"Bearer {api_key}", "content-type": "application/json"}
    else:
        payload = {
            "model": model,
            "input": prompt,
            "response_format": {
                "type": "json_schema",
                "json_schema": {
                    "name": "portfolio_analysis",
                    "schema": {
                        "type": "object",
                        "properties": {
                            "tickers": {"type": "array", "items": {"type": "string"}},
                            "sentiment_score": {"type": "integer", "minimum": 0, "maximum": 100},
                            "confidence_score": {"type": "integer", "minimum": 0, "maximum": 100},
                            "logic_breakdown": {"type": "string"},
                            "data_verifier": {"type": "array", "items": {"type": "string"}},
                            "suggested_move": {"type": "string"},
                            "portfolio_diagnosis": {"type": "string"},
                            "risk_flags": {"type": "array", "items": {"type": "string"}},
                            "top_actions": {
                                "type": "array",
                                "items": {
                                    "type": "object",
                                    "properties": {
                                        "ticker":   {"type": "string"},
                                        "action":   {"type": "string"},
                                        "reason":   {"type": "string"},
                                        "priority": {"type": "string"},
                                    },
                                },
                            },
                        },
                        "required": sorted(REQUIRED_ANALYSIS_KEYS),
                    },
                },
            },
        }
        headers = {"Authorization": f"Bearer {api_key}"}

    for attempt in (1, 2):
        try:
            async with httpx.AsyncClient(timeout=120.0) as client:
                response = await client.post(endpoint, json=payload, headers=headers)
                response.raise_for_status()
                data = response.json()
        except Exception as exc:
            logger.warning("LLM call failed (%s), using fallback", exc)
            return finalize(_fallback_analysis(sanitized_text))

        if use_ollama:
            # Ollama returns raw text in "response"; parse its JSON content.
            raw_text = _extract_ollama_text(data)
            parsed = _parse_json_from_text_block(raw_text) if raw_text else None
            if _is_valid_analysis(parsed):
                parsed.setdefault("provider", "ollama")
                return finalize(parsed)
            problem = f"ollama reply chars={len(raw_text or '')}"
        else:
            analysis = _extract_analysis_payload(data)
            if analysis:
                analysis.setdefault("provider", "cloud")
                return finalize(analysis)
            problem = _describe_reply(data)

        logger.warning("LLM reply unusable (attempt %d/2): %s", attempt, problem)

    return finalize(_fallback_analysis(sanitized_text))
