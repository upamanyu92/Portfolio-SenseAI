import os
import unittest
from unittest.mock import AsyncMock, MagicMock, patch

from app.analyzer import get_portfolio_analysis, sanitize_data


class AnalyzerTests(unittest.IsolatedAsyncioTestCase):
    def test_sanitize_data_redacts_pan_and_ids(self) -> None:
        text = "Client ABCDE1234F called from 9876543210"
        sanitized = sanitize_data(text)

        self.assertIn("[PAN_REDACTED]", sanitized)
        self.assertIn("[ID_REDACTED]", sanitized)
        self.assertNotIn("ABCDE1234F", sanitized)
        self.assertNotIn("9876543210", sanitized)

    async def test_fallback_analysis_shape(self) -> None:
        result = await get_portfolio_analysis("HOLDINGS INFY TCS")

        self.assertIn("confidence_score", result)
        self.assertIn("logic_breakdown", result)
        self.assertIn("data_verifier", result)
        self.assertGreaterEqual(result["sentiment_score"], 0)
        self.assertLessEqual(result["sentiment_score"], 100)

    @patch.dict(
        os.environ,
        {
            "CLOUD_LLM_ENDPOINT": "https://example.com/llm",
            "CLOUD_LLM_API_KEY": "secret",
            "CLOUD_LLM_MODEL": "gemini-1.5-flash",
        },
        clear=False,
    )
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_cloud_analysis_path(self, mock_async_client: MagicMock) -> None:
        response = MagicMock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "analysis": {
                "tickers": ["INFY"],
                "sentiment_score": 62,
                "confidence_score": 91,
                "logic_breakdown": "Mocked cloud response",
                "data_verifier": ["Headline A"],
                "suggested_move": "Hold",
            }
        }
        client = AsyncMock()
        client.post.return_value = response
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("INFY 100")
        self.assertEqual(result["provider"], "cloud")
        self.assertEqual(result["tickers"], ["INFY"])

        # The model is told it has no news or market data, so it can't claim to.
        payload = client.post.call_args.kwargs["json"]
        self.assertIn("no access to news, live prices or market data", str(payload))

    @patch.dict(os.environ, {"CLOUD_LLM_ENDPOINT": "", "CLOUD_LLM_API_KEY": "", "ANTHROPIC_API_KEY": ""}, clear=False)
    async def test_fallback_does_not_claim_news_or_market_data(self) -> None:
        result = await get_portfolio_analysis("HOLDINGS INFY TCS")

        self.assertEqual(result["provider"], "fallback")
        self.assertIn("No AI model, news or market data was used", result["logic_breakdown"])
        self.assertTrue(all("live market data" not in flag for flag in result["risk_flags"]))


NVIDIA_ENV = {
    "CLOUD_LLM_ENDPOINT": "https://integrate.api.nvidia.com/v1",
    "CLOUD_LLM_API_KEY": "test-key",
    "CLOUD_LLM_MODEL": "nvidia/nemotron-3.5-lightning-30b-a3b",
    "ANTHROPIC_API_KEY": "",
    "CLOUD_LLM_ENABLE_THINKING": "",
}


def _openai_response(content: str) -> MagicMock:
    response = MagicMock()
    response.raise_for_status.return_value = None
    response.json.return_value = {
        "choices": [
            {
                "message": {
                    "role": "assistant",
                    "content": content,
                    "reasoning_content": "Thinking about {braces} that are not the answer",
                }
            }
        ]
    }
    return response


ANALYSIS_JSON = (
    '{"tickers": ["INFY"], "sentiment_score": 58, "confidence_score": 74, '
    '"logic_breakdown": "IT-heavy", "data_verifier": ["1 holding"], "suggested_move": "Diversify", '
    '"risk_flags": ["Concentration"], "top_actions": [{"ticker": "INFY", "action": "HOLD", '
    '"reason": "Core position", "priority": "medium"}]}'
)


class OpenAICompatibleTests(unittest.IsolatedAsyncioTestCase):
    @patch.dict(os.environ, NVIDIA_ENV, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_openai_compatible_chat_path(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response(f"```json\n{ANALYSIS_JSON}\n```")
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("INFY 25")

        self.assertEqual(result["provider"], "cloud")
        self.assertEqual(result["sentiment_score"], 58)
        self.assertEqual(result["top_actions"][0]["action"], "HOLD")
        url = client.post.call_args.args[0]
        payload = client.post.call_args.kwargs["json"]
        headers = client.post.call_args.kwargs["headers"]
        self.assertEqual(url, "https://integrate.api.nvidia.com/v1/chat/completions")
        self.assertEqual(payload["model"], "nvidia/nemotron-3.5-lightning-30b-a3b")
        self.assertEqual(payload["messages"][-1]["role"], "user")
        self.assertNotIn("input", payload)
        self.assertNotIn("chat_template_kwargs", payload)  # only sent when configured
        self.assertEqual(headers["Authorization"], "Bearer test-key")

    @patch.dict(os.environ, {**NVIDIA_ENV, "CLOUD_LLM_ENABLE_THINKING": "true", "CLOUD_LLM_REASONING_BUDGET": "2048"}, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_thinking_toggle_and_think_blocks(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response(f"<think>weigh {{risk}} first</think>{ANALYSIS_JSON}")
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("INFY 25")

        self.assertEqual(result["sentiment_score"], 58)
        payload = client.post.call_args.kwargs["json"]
        self.assertEqual(payload["chat_template_kwargs"], {"enable_thinking": True})
        self.assertEqual(payload["reasoning_budget"], 2048)
        self.assertEqual(payload["max_tokens"], 1500 + 2048)

    @patch.dict(os.environ, {**NVIDIA_ENV, "CLOUD_LLM_ENABLE_THINKING": "false"}, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_thinking_disabled_and_malformed_reply_falls_back(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response("Sorry, I can't help with that.")
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("HOLDINGS INFY")

        self.assertEqual(result["provider"], "fallback")
        payload = client.post.call_args.kwargs["json"]
        self.assertEqual(payload["chat_template_kwargs"], {"enable_thinking": False})
        self.assertNotIn("reasoning_budget", payload)


class ReplyRobustnessTests(unittest.IsolatedAsyncioTestCase):
    """Intermittent unusable replies from the live model must not drop the AI's judgement."""

    def test_parser_recovers_common_model_mistakes(self) -> None:
        from app.analyzer import _parse_json_from_text_block

        trailing_commas = '{"sentiment_score": 60, "confidence_score": 70, "logic_breakdown": "x", "suggested_move": "y", "risk_flags": ["a",],}'
        self.assertEqual(_parse_json_from_text_block(trailing_commas)["risk_flags"], ["a"])

        prose_after = 'Here you go:\n{"sentiment_score": 60, "confidence_score": 70, "logic_breakdown": "x", "suggested_move": "y"}\nNote: {braces} in a remark.'
        self.assertEqual(_parse_json_from_text_block(prose_after)["sentiment_score"], 60)

        aliased = '{"sentiment": 61, "confidence": 72, "reasoning": "x", "suggestion": "y", "actions": []}'
        parsed = _parse_json_from_text_block(aliased)
        self.assertEqual((parsed["sentiment_score"], parsed["confidence_score"], parsed["logic_breakdown"], parsed["suggested_move"]), (61, 72, "x", "y"))

    @patch.dict(os.environ, NVIDIA_ENV, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_unusable_reply_is_retried_once(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.side_effect = [_openai_response("I think the portfolio is fine."), _openai_response(ANALYSIS_JSON)]
        mock_async_client.return_value.__aenter__.return_value = client

        with self.assertLogs("app.analyzer", level="WARNING") as logs:
            result = await get_portfolio_analysis("INFY 25")

        self.assertEqual(result["provider"], "cloud")
        self.assertEqual(client.post.call_count, 2)
        self.assertIn("LLM reply unusable (attempt 1/2): finish_reason=None content_chars=30 reasoning_chars=47 no JSON object", logs.output[0])
        self.assertNotIn("portfolio is fine", logs.output[0])  # content is never logged

    @patch.dict(os.environ, NVIDIA_ENV, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_falls_back_after_two_unusable_replies(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response('{"sentiment_score": 60}')
        mock_async_client.return_value.__aenter__.return_value = client

        with self.assertLogs("app.analyzer", level="WARNING") as logs:
            result = await get_portfolio_analysis("INFY 25")

        self.assertEqual(result["provider"], "fallback")
        self.assertEqual(client.post.call_count, 2)
        self.assertIn("missing keys confidence_score,logic_breakdown,suggested_move", logs.output[-1])


class DeterministicFactsTests(unittest.IsolatedAsyncioTestCase):
    """The model contributes judgement; every figure comes from app.metrics."""

    HOLDINGS = [
        {"name": "INFY", "instrument_type": "stock", "quantity": 25, "invested_value": 32000, "current_value": 38750},
        {"name": "NTPC", "instrument_type": "stock", "quantity": 120, "invested_value": 21000, "current_value": 19800},
        {"name": "HDFCBANK", "instrument_type": "stock", "quantity": 15, "invested_value": 24000, "current_value": 25350},
    ]

    # What the live model actually returned, including its wrong figures and sector claim.
    MODEL_REPLY = (
        '{"tickers": ["NTPC"], "sentiment_score": 65, "confidence_score": 85, '
        '"logic_breakdown": "NTPC fell by 15% while INFY gained 21%.", '
        '"suggested_move": "Review underperformer NTPC and overweight INFY.", '
        '"portfolio_diagnosis": "Mixed performance with one loss of ₹3,150 and two gains.", '
        '"data_verifier": ["Headline A"], '
        '"risk_flags": ["NTPC unrealized loss", "Sector concentration in financials at 60%"], '
        '"top_actions": [{"ticker": "NTPC", "action": "sell", "reason": "Significant unrealized loss at 15% decline.", "priority": "HIGH"}, '
        '{"ticker": "Infosys", "action": "HOLD", "reason": "Strong gain, maintain position.", "priority": "medium"}, '
        '{"ticker": "Gold ETF", "action": "BUY", "reason": "Add a hedge.", "priority": "low"}]}'
    )

    @patch.dict(os.environ, NVIDIA_ENV, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_model_figures_replaced_by_computed_ones(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response(self.MODEL_REPLY)
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("PAN [PAN_REDACTED]", holdings=self.HOLDINGS, source_count=1)

        # The prompt carries exact facts and forbids the model from calculating.
        prompt = client.post.call_args.kwargs["json"]["messages"][-1]["content"]
        self.assertIn("NTPC [stock, Utilities, Equity]: 23.6% of portfolio, P&L -₹1,200 (-5.71%)", prompt)
        self.assertIn("Do not calculate, estimate or write any numbers", prompt)

        # Judgement kept, the model's numbers removed.
        self.assertEqual(result["sentiment_score"], 65)
        self.assertEqual(result["logic_breakdown"], "NTPC fell while INFY gained.")
        self.assertEqual(result["portfolio_diagnosis"], "Mixed performance with one loss and two gains.")
        self.assertNotIn("15", result["top_actions"][0]["reason"])

        # Exact figures attached by code, matched to holdings.
        ntpc = result["top_actions"][0]
        self.assertEqual((ntpc["ticker"], ntpc["action"], ntpc["priority"]), ("NTPC", "SELL", "high"))
        self.assertEqual(ntpc["reason"], "Significant unrealized loss decline. — 23.6% of portfolio, P&L -₹1,200 (-5.71%)")
        # A name that can't be matched to a holding is kept as given, with no figures attached.
        self.assertEqual(result["top_actions"][1]["ticker"], "Infosys")
        self.assertEqual(result["top_actions"][1]["reason"], "Strong gain, maintain position.")
        self.assertEqual(result["top_actions"][2]["reason"], "Add a hedge.")  # new instrument: no figures

        # Rule-based flags come first and carry the real numbers; model flags are kept without figures.
        self.assertEqual(result["risk_flags"][0], "INFY is 46.2% of the portfolio (single-position risk)")
        self.assertIn("IT sector is 46.2% of the portfolio", result["risk_flags"])
        self.assertIn("Sector concentration in financials", result["risk_flags"])
        self.assertFalse(any("60%" in f for f in result["risk_flags"]))

        # Tickers, verifier notes and metrics are deterministic.
        self.assertEqual(result["tickers"], ["INFY", "HDFCBANK", "NTPC"])
        self.assertEqual(result["data_verifier"][0], "3 holdings parsed from 1 statement")
        self.assertEqual(result["data_verifier"][-1], "1 personal identifier redacted before analysis")
        self.assertEqual(result["metrics"]["total_pnl"], 6900.0)

    @patch.dict(os.environ, {"CLOUD_LLM_ENDPOINT": "", "CLOUD_LLM_API_KEY": "", "ANTHROPIC_API_KEY": ""}, clear=False)
    async def test_fallback_also_gets_exact_figures(self) -> None:
        result = await get_portfolio_analysis("INFY NTPC HDFCBANK", holdings=self.HOLDINGS)

        self.assertEqual(result["provider"], "fallback")
        self.assertEqual(result["risk_flags"][0], "INFY is 46.2% of the portfolio (single-position risk)")
        self.assertIn("Offline fallback mode — no AI model assessed this portfolio", result["risk_flags"])
        self.assertEqual(result["metrics"]["total_invested"], 77000.0)


if __name__ == "__main__":
    unittest.main()
