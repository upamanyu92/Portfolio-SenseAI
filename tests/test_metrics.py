import unittest

from app.metrics import (
    classify_asset,
    classify_sector,
    compute_metrics,
    inr,
    metrics_payload,
    pct,
    prompt_facts,
    risk_flags,
    verification_notes,
)

# The synthetic portfolio from the production smoke test where the model miscalculated.
PROD_EXAMPLE = [
    {"name": "INFY", "instrument_type": "stock", "quantity": 25, "invested_value": 32000, "current_value": 38750},
    {"name": "NTPC", "instrument_type": "stock", "quantity": 120, "invested_value": 21000, "current_value": 19800},
    {"name": "HDFCBANK", "instrument_type": "stock", "quantity": 15, "invested_value": 24000, "current_value": 25350},
]


class FormattingTests(unittest.TestCase):
    def test_inr_uses_indian_grouping(self) -> None:
        self.assertEqual(inr(123456.78), "₹1,23,456.78")
        self.assertEqual(inr(123456789.1), "₹12,34,56,789.1")
        self.assertEqual(inr(-1200), "-₹1,200")
        self.assertEqual(inr(999), "₹999")

    def test_pct(self) -> None:
        self.assertEqual(pct(46.1859), "46.2%")
        self.assertEqual(pct(-5.714, signed=True, decimals=2), "-5.71%")
        self.assertEqual(pct(21.09375, signed=True, decimals=2), "+21.09%")


class ClassificationTests(unittest.TestCase):
    def test_sectors_for_known_stocks_only(self) -> None:
        self.assertEqual(classify_sector("HDFC Bank Ltd", "stock"), "Financials")
        self.assertEqual(classify_sector("HDFCBANK", "stock"), "Financials")
        self.assertEqual(classify_sector("Infosys Limited", "stock"), "IT")
        self.assertEqual(classify_sector("NTPC", "stock"), "Utilities")
        self.assertIsNone(classify_sector("Some Smallcap Pvt", "stock"))
        self.assertIsNone(classify_sector("HDFC Flexi Cap Fund", "mutual_fund"))

    def test_asset_classes(self) -> None:
        self.assertEqual(classify_asset("Nippon India ETF Gold BeES"), "Gold")
        self.assertEqual(classify_asset("HDFC Corporate Bond Fund"), "Debt")
        self.assertEqual(classify_asset("Some Fund", "Debt - Short Duration"), "Debt")
        self.assertEqual(classify_asset("Goldiam International"), "Equity")


class MetricsTests(unittest.TestCase):
    def test_exact_figures_for_production_example(self) -> None:
        m = compute_metrics(PROD_EXAMPLE)
        self.assertEqual([h.name for h in m.holdings], ["INFY", "HDFCBANK", "NTPC"])
        ntpc = m.find("NTPC")
        self.assertAlmostEqual(ntpc.pnl, -1200.0)
        self.assertAlmostEqual(ntpc.pnl_pct, -5.714285714, places=6)
        self.assertAlmostEqual(m.total_invested, 77000.0)
        self.assertAlmostEqual(m.total_current, 83900.0)
        self.assertAlmostEqual(m.total_pnl, 6900.0)
        self.assertAlmostEqual(m.holdings[0].weight, 38750 / 83900)
        self.assertEqual(dict(m.sector_mix).keys(), {"IT", "Financials", "Utilities"})
        self.assertEqual(ntpc.facts(), "23.6% of portfolio, P&L -₹1,200 (-5.71%)")

    def test_rule_flags_match_the_data(self) -> None:
        flags = risk_flags(compute_metrics(PROD_EXAMPLE))
        self.assertEqual(
            flags,
            [
                "INFY is 46.2% of the portfolio (single-position risk)",
                "IT sector is 46.2% of the portfolio",
                "Only 3 holdings: concentrated portfolio",
                "No debt allocation (100.0% equity)",
            ],
        )
        # The misleading claims from the live run are impossible here.
        self.assertFalse(any("Financials" in f for f in flags))
        self.assertFalse(any("15" in f for f in flags))

    def test_deep_loss_and_merging_duplicates(self) -> None:
        m = compute_metrics([
            {"name": "TCS", "instrument_type": "stock", "invested_value": 300, "current_value": 200},
            {"name": "tcs", "instrument_type": "stock", "invested_value": 100, "current_value": 50},
            {"name": "Unpriced", "instrument_type": "stock", "invested_value": 100},
        ])
        tcs = m.find("TCS")
        self.assertAlmostEqual(tcs.invested, 400)
        self.assertAlmostEqual(tcs.pnl_pct, -37.5)
        self.assertIsNone(m.find("Unpriced").pnl)
        self.assertEqual(m.find("Unpriced").value, 100)  # weighted by invested when unpriced
        self.assertIn("TCS is down 37.5% (₹150 unrealised loss)", risk_flags(m))
        self.assertAlmostEqual(m.total_pnl, -150)  # unpriced holding excluded from P&L

    def test_prompt_facts_and_payload(self) -> None:
        m = compute_metrics(PROD_EXAMPLE)
        facts = prompt_facts(m)
        self.assertIn("Totals: invested ₹77,000, current ₹83,900, P&L +₹6,900 (+8.96%)", facts)
        self.assertIn("- NTPC [stock, Utilities, Equity]: 23.6% of portfolio, P&L -₹1,200 (-5.71%)", facts)
        payload = metrics_payload(m)
        self.assertEqual(payload["total_pnl"], 6900.0)
        self.assertEqual(payload["holdings"][2]["pnl_pct"], -5.71)
        self.assertEqual(prompt_facts(compute_metrics([])), "No structured holdings were extracted; only statement text is available.")
        self.assertIsNone(metrics_payload(compute_metrics([])))

    def test_verification_notes(self) -> None:
        notes = verification_notes(compute_metrics(PROD_EXAMPLE), source_count=2, redactions=1)
        self.assertEqual(notes[0], "3 holdings parsed from 2 statements")
        self.assertIn("all figures computed by the app, not the AI", notes[1])
        self.assertEqual(notes[2], "1 personal identifier redacted before analysis")


if __name__ == "__main__":
    unittest.main()
