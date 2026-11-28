"""Deterministic portfolio metrics.

Every number the product shows or gives to the LLM is computed here, never by the model:
P&L, P&L %, weights, totals, concentration, asset-class and sector mix, and rule-based
risk flags. The LLM only receives these as facts and contributes judgement.
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from decimal import ROUND_HALF_UP, Decimal
from typing import Any, Iterable

# ── Thresholds (mirrors android/.../domain/Insights.kt) ─────────────────────────
SINGLE_POSITION_LIMIT = 0.25
TOP3_LIMIT = 0.60
SECTOR_LIMIT = 0.40
GOLD_LIMIT = 0.20
DEEP_LOSS_PCT = -20.0
MIN_HOLDINGS = 5
MAX_FLAGS = 5

# ── Classification ───────────────────────────────────────────────────────────────
_GOLD = re.compile(r"\bGOLD\b|GOLDBEES|\bSGB\b|SOVEREIGN GOLD")
_DEBT = re.compile(
    r"\bDEBT\b|\bLIQUID\b|\bGILT\b|\bBONDS?\b|CORPORATE BOND|BANKING (AND|&) PSU|MONEY MARKET|"
    r"\bOVERNIGHT\b|\bDURATION\b|CREDIT RISK|FIXED MATURITY|\bFMP\b|\bTREASURY\b|T-BILL|FLOATER|"
    r"CONSERVATIVE HYBRID|\bINCOME FUND\b"
)
_SUFFIXES = re.compile(r"\b(LTD|LIMITED|EQ|NSE|BSE)\b")

# Sector for large, frequently held Indian stocks (NSE symbols plus common company names).
# Unlisted names stay unclassified rather than guessed.
_SECTORS: dict[str, list[str]] = {
    "Financials": [
        "HDFCBANK", "ICICIBANK", "SBIN", "STATEBANKOFINDIA", "KOTAKBANK", "AXISBANK", "INDUSINDBK",
        "BAJFINANCE", "BAJAJFINANCE", "BAJAJFINSV", "HDFCLIFE", "SBILIFE", "ICICIPRULI", "SHRIRAMFIN",
        "BANKBARODA", "PNB", "CANBK", "IDFCFIRSTB", "LICI", "LICINDIA", "CHOLAFIN", "MUTHOOTFIN",
        "HDFCBANKLIMITED", "ICICIBANKLIMITED", "KOTAKMAHINDRABANK", "AXISBANKLIMITED",
    ],
    "IT": [
        "INFY", "INFOSYS", "TCS", "TATACONSULTANCYSERVICES", "HCLTECH", "HCLTECHNOLOGIES", "WIPRO",
        "TECHM", "TECHMAHINDRA", "LTIM", "LTIMINDTREE", "PERSISTENT", "COFORGE", "MPHASIS",
    ],
    "Energy": ["RELIANCE", "RELIANCEINDUSTRIES", "ONGC", "BPCL", "IOC", "HINDPETRO", "GAIL", "COALINDIA"],
    "Utilities": ["NTPC", "POWERGRID", "NHPC", "TATAPOWER", "ADANIPOWER", "ADANIGREEN", "NTPCGREEN", "SJVN"],
    "FMCG": ["HINDUNILVR", "HINDUSTANUNILEVER", "ITC", "NESTLEIND", "BRITANNIA", "TATACONSUM", "DABUR", "MARICO"],
    "Consumer": ["TITAN", "ASIANPAINT", "ASIANPAINTS", "TRENT", "DMART", "ZOMATO", "ETERNAL", "PIDILITIND"],
    "Auto": ["MARUTI", "TATAMOTORS", "M&M", "MM", "MAHINDRA", "BAJAJ-AUTO", "BAJAJAUTO", "EICHERMOT", "HEROMOTOCO", "TVSMOTOR"],
    "Pharma & Healthcare": ["SUNPHARMA", "DRREDDY", "CIPLA", "DIVISLAB", "APOLLOHOSP", "LUPIN", "TORNTPHARM"],
    "Metals & Mining": ["TATASTEEL", "JSWSTEEL", "HINDALCO", "VEDL", "NATIONALUM", "NALCO", "NMDC", "SAIL", "ADANIENT"],
    "Materials": ["ULTRACEMCO", "GRASIM", "SHREECEM", "AMBUJACEM"],
    "Industrials": ["LT", "LARSEN", "LARSENTOUBRO", "BEL", "HAL", "SIEMENS", "ABB", "ADANIPORTS", "BHEL"],
    "Telecom": ["BHARTIARTL", "BHARTIAIRTEL", "IDEA", "VODAFONEIDEA"],
}
_SECTOR_BY_KEY = {key: sector for sector, keys in _SECTORS.items() for key in keys}


def _norm(text: str) -> str:
    return re.sub(r"[^A-Z0-9&\-]", "", _SUFFIXES.sub("", text.upper()))


def classify_asset(name: str, category: str = "") -> str:
    text = f"{name} {category}".upper()
    if _GOLD.search(text):
        return "Gold"
    if _DEBT.search(text):
        return "Debt"
    return "Equity"


def classify_sector(name: str, instrument_type: str) -> str | None:
    """Sector for stocks we can identify; None for funds and unknown names."""
    if instrument_type != "stock":
        return None
    candidates = [_norm(name)]
    first = name.strip().split()[0] if name.strip() else ""
    if first:
        candidates.append(_norm(first))
    for key in candidates:
        if key in _SECTOR_BY_KEY:
            return _SECTOR_BY_KEY[key]
    return None


# ── Formatting (Indian grouping, like the clients) ─────────────────────────────
def inr(value: float) -> str:
    q = Decimal(str(value)).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)
    sign = "-" if q < 0 else ""
    whole, _, frac = f"{abs(q):f}".partition(".")
    frac = frac.rstrip("0")
    if len(whole) > 3:
        head, tail = whole[:-3], whole[-3:]
        groups = []
        while len(head) > 2:
            groups.insert(0, head[-2:])
            head = head[:-2]
        if head:
            groups.insert(0, head)
        whole = ",".join(groups + [tail])
    return f"{sign}₹{whole}" + (f".{frac}" if frac else "")


def signed_inr(value: float) -> str:
    return ("+" if value >= 0 else "") + inr(value)


def pct(value: float, signed: bool = False, decimals: int = 1) -> str:
    q = Decimal(str(value)).quantize(Decimal(1).scaleb(-decimals), rounding=ROUND_HALF_UP)
    text = f"{q:f}%"
    return ("+" + text) if signed and q >= 0 else text


# ── Model ────────────────────────────────────────────────────────────────────────
@dataclass
class HoldingMetrics:
    name: str
    instrument_type: str
    category: str
    asset_class: str
    sector: str | None
    invested: float | None
    current: float | None
    value: float
    weight: float = 0.0

    @property
    def pnl(self) -> float | None:
        if self.invested is None or self.current is None:
            return None
        return self.current - self.invested

    @property
    def pnl_pct(self) -> float | None:
        if self.pnl is None or not self.invested:
            return None
        return self.pnl / self.invested * 100

    def facts(self) -> str:
        """One-line exact figures for this holding, used in prompts and action reasons."""
        parts = [f"{pct(self.weight * 100)} of portfolio"]
        if self.pnl is not None:
            parts.append(f"P&L {signed_inr(self.pnl)}" + (f" ({pct(self.pnl_pct, signed=True, decimals=2)})" if self.pnl_pct is not None else ""))
        return ", ".join(parts)


@dataclass
class PortfolioMetrics:
    holdings: list[HoldingMetrics] = field(default_factory=list)
    total_value: float = 0.0

    @property
    def has_values(self) -> bool:
        return self.total_value > 0

    @property
    def priced(self) -> list[HoldingMetrics]:
        return [h for h in self.holdings if h.pnl is not None]

    @property
    def total_invested(self) -> float:
        return sum(h.invested or 0.0 for h in self.holdings)

    @property
    def total_current(self) -> float:
        return sum(h.current or 0.0 for h in self.holdings)

    @property
    def total_pnl(self) -> float:
        return sum(h.pnl for h in self.priced)

    @property
    def total_pnl_pct(self) -> float | None:
        basis = sum(h.invested for h in self.priced)
        return self.total_pnl / basis * 100 if basis else None

    @property
    def top3_weight(self) -> float:
        return sum(h.weight for h in self.holdings[:3])

    @property
    def effective_holdings(self) -> float:
        hhi = sum(h.weight ** 2 for h in self.holdings)
        return 1 / hhi if hhi else 0.0

    def mix(self, key) -> list[tuple[str, float]]:
        totals: dict[str, float] = {}
        for h in self.holdings:
            label = key(h)
            if label:
                totals[label] = totals.get(label, 0.0) + h.value
        if not self.total_value:
            return []
        return sorted(((k, v / self.total_value) for k, v in totals.items()), key=lambda kv: -kv[1])

    @property
    def asset_mix(self) -> list[tuple[str, float]]:
        return self.mix(lambda h: h.asset_class)

    @property
    def sector_mix(self) -> list[tuple[str, float]]:
        return self.mix(lambda h: h.sector)

    def find(self, ticker: str) -> HoldingMetrics | None:
        """Match an LLM-provided ticker/name to a holding (exact, normalised, or first word)."""
        want = _norm(ticker)
        if not want:
            return None
        for h in self.holdings:
            if _norm(h.name) == want:
                return h
        for h in self.holdings:
            first = h.name.strip().split()[0] if h.name.strip() else ""
            if _norm(first) == want or _norm(h.name).startswith(want):
                return h
        return None


def _num(value: Any) -> float | None:
    if value is None or value == "":
        return None
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def compute_metrics(holdings: Iterable[dict[str, Any]]) -> PortfolioMetrics:
    merged: dict[tuple[str, str], dict[str, Any]] = {}
    for raw in holdings or []:
        name = str(raw.get("name") or "").strip()
        if not name:
            continue
        itype = str(raw.get("instrument_type") or "stock")
        key = (name.upper(), itype)
        inv, cur = _num(raw.get("invested_value")), _num(raw.get("current_value"))
        slot = merged.setdefault(key, {"name": name, "type": itype, "category": str(raw.get("category") or "").strip(), "inv": None, "cur": None})
        if inv is not None:
            slot["inv"] = (slot["inv"] or 0.0) + inv
        if cur is not None:
            slot["cur"] = (slot["cur"] or 0.0) + cur

    items = []
    for s in merged.values():
        value = s["cur"] if s["cur"] and s["cur"] > 0 else (s["inv"] if s["inv"] and s["inv"] > 0 else 0.0)
        items.append(
            HoldingMetrics(
                name=s["name"],
                instrument_type=s["type"],
                category=s["category"],
                asset_class=classify_asset(s["name"], s["category"]),
                sector=classify_sector(s["name"], s["type"]),
                invested=s["inv"],
                current=s["cur"],
                value=value,
            )
        )
    total = sum(h.value for h in items)
    for h in items:
        h.weight = h.value / total if total else 0.0
    items.sort(key=lambda h: -h.value)
    return PortfolioMetrics(holdings=items, total_value=total)


# ── Deterministic outputs ───────────────────────────────────────────────────────
def risk_flags(m: PortfolioMetrics) -> list[str]:
    """Rule-based flags with exact figures, most severe first."""
    if not m.has_values:
        return []
    high, medium, low = [], [], []
    top = m.holdings[0]
    if top.weight > SINGLE_POSITION_LIMIT:
        high.append(f"{top.name} is {pct(top.weight * 100)} of the portfolio (single-position risk)")
    elif len(m.holdings) > 3 and m.top3_weight > TOP3_LIMIT:
        medium.append(f"Top 3 holdings are {pct(m.top3_weight * 100)} of the portfolio")
    for h in m.holdings:
        if h.pnl_pct is not None and h.pnl_pct <= DEEP_LOSS_PCT:
            high.append(f"{h.name} is down {pct(abs(h.pnl_pct))} ({inr(abs(h.pnl))} unrealised loss)")
    sectors = m.sector_mix
    if sectors and sectors[0][1] > SECTOR_LIMIT:
        medium.append(f"{sectors[0][0]} sector is {pct(sectors[0][1] * 100)} of the portfolio")
    if len(m.holdings) < MIN_HOLDINGS:
        medium.append(f"Only {len(m.holdings)} holding{'s' if len(m.holdings) != 1 else ''}: concentrated portfolio")
    mix = dict(m.asset_mix)
    if mix.get("Gold", 0.0) > GOLD_LIMIT:
        medium.append(f"Gold is {pct(mix['Gold'] * 100)} of the portfolio")
    if "Debt" not in mix:
        low.append(f"No debt allocation ({pct(mix.get('Equity', 0.0) * 100)} equity)")
    return (high + medium + low)[:MAX_FLAGS]


def verification_notes(m: PortfolioMetrics, source_count: int, redactions: int) -> list[str]:
    notes = []
    if m.holdings:
        notes.append(
            f"{len(m.holdings)} holding{'s' if len(m.holdings) != 1 else ''} parsed from "
            f"{source_count} statement{'s' if source_count != 1 else ''}"
        )
        if m.priced:
            notes.append(
                f"Totals: invested {inr(m.total_invested)}, current {inr(m.total_current)}; "
                "all figures computed by the app, not the AI"
            )
    else:
        notes.append("No structured holdings found; analysis used statement text only")
    if redactions:
        notes.append(f"{redactions} personal identifier{'s' if redactions != 1 else ''} redacted before analysis")
    return notes


def prompt_facts(m: PortfolioMetrics) -> str:
    """Exact figures for the LLM. It is told these are authoritative and must not be recomputed."""
    if not m.holdings:
        return "No structured holdings were extracted; only statement text is available."
    lines = []
    if m.priced:
        total_pct = m.total_pnl_pct
        lines.append(
            f"Totals: invested {inr(m.total_invested)}, current {inr(m.total_current)}, "
            f"P&L {signed_inr(m.total_pnl)}" + (f" ({pct(total_pct, signed=True, decimals=2)})" if total_pct is not None else "")
        )
    lines.append(f"Holdings: {len(m.holdings)}; behaves like {m.effective_holdings:.1f} equally weighted holdings")
    if m.has_values:
        lines.append(f"Largest: {m.holdings[0].name} {pct(m.holdings[0].weight * 100)}; top 3: {pct(m.top3_weight * 100)}")
        lines.append("Asset mix: " + ", ".join(f"{k} {pct(v * 100)}" for k, v in m.asset_mix))
        sectors = m.sector_mix
        if sectors:
            known = sum(v for _, v in sectors)
            lines.append(
                "Sector mix (identified stocks only): " + ", ".join(f"{k} {pct(v * 100)}" for k, v in sectors)
                + (f"; unclassified {pct((1 - known) * 100)}" if known < 0.999 else "")
            )
    lines.append("Per holding (largest first):")
    for h in m.holdings:
        label = f"{h.name} [{h.instrument_type}" + (f", {h.sector}" if h.sector else "") + (f", {h.category}" if h.category else "") + f", {h.asset_class}]"
        lines.append(f"- {label}: {h.facts()}")
    flags = risk_flags(m)
    if flags:
        lines.append("Rule-based flags already shown to the user: " + "; ".join(flags))
    return "\n".join(lines)


def metrics_payload(m: PortfolioMetrics) -> dict[str, Any] | None:
    """Machine-readable figures returned with the analysis (for clients and audits)."""
    if not m.holdings:
        return None
    r2 = lambda v: None if v is None else round(v, 2)  # noqa: E731
    return {
        "total_invested": r2(m.total_invested),
        "total_current": r2(m.total_current),
        "total_pnl": r2(m.total_pnl),
        "total_pnl_pct": r2(m.total_pnl_pct),
        "effective_holdings": r2(m.effective_holdings),
        "top3_weight_pct": r2(m.top3_weight * 100),
        "asset_mix_pct": {k: r2(v * 100) for k, v in m.asset_mix},
        "sector_mix_pct": {k: r2(v * 100) for k, v in m.sector_mix},
        "holdings": [
            {
                "name": h.name,
                "asset_class": h.asset_class,
                "sector": h.sector,
                "weight_pct": r2(h.weight * 100),
                "pnl": r2(h.pnl),
                "pnl_pct": r2(h.pnl_pct),
            }
            for h in m.holdings
        ],
    }
