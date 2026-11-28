# Android enhancement plan — v1.1

Status: **implemented** (all P1–P4 items and content fixes), covered by unit and screenshot tests.

Goal: turn the Android client from a "view the last upload" screen into a tool retail investors return to:
remember their portfolio, explain it with real numbers, and help them act (rebalance, plan, harvest losses)
— without new backend endpoints and without sending more data off the device.

## Findings that drove the plan

| Gap in v1.0 | Impact |
|---|---|
| Analysis lives only in memory; closing the app loses it | Users re-upload every session; no history |
| "Asset Allocation" splits 100% equally across AI tickers; "Asset Transparency" is hard-coded sample data | Charts look real but are not the user's portfolio |
| Total value / P&L not on the dashboard | The number users care about most is two taps away |
| No planning tools; Learn content describes SIP, rebalancing, gold but the app can't compute them | Education without action |
| Learn tax content predates the July 2024 changes (LTCG 12.5% above ₹1.25 lakh, STCG 20%); SGB tranches paused since Feb 2024 | Incorrect guidance |
| No privacy controls, no export | Hard to use in public / share with an advisor |
| Polling never stops on `not_found`; an interrupted job is lost on restart | Stuck "Parsing" rows |

Market scan: Indian trackers (Kuvera, Dezerv, MProfit, INDmoney) lead with health checks, goal planning,
rebalancing alerts and tax harvesting. XIRR, MF overlap and capital-gains reports need transaction
dates or scheme constituents the backend does not return yet, so they are out of scope.

## Scope (all on-device, Android-free domain code with unit tests)

### P1 — Keep the portfolio
- **Local persistence** of the last analysis, upload history and analysis snapshots
  (app-private JSON file, atomic writes, excluded from backup). Restored on launch.
- **Resume after restart**: jobs that were mid-analysis resume polling; interrupted uploads are marked failed.
  `not_found` is treated as terminal (expired/unknown job).
- **Portfolio trend**: every completed analysis stores a snapshot (value, invested, AI sentiment); the dashboard
  shows change since the previous analysis and a sparkline.
- **Clear saved data** in Account.

### P2 — Real insights
- **Value-weighted allocation** (top holdings + Others) replaces the equal-split placeholder when holding values exist.
- **Asset-class mix** (Equity / Debt / Gold, classified from name + category) replaces the sample transparency donut.
- **Portfolio Value card**: current value, invested, P&L, change since last analysis.
- **Diversification score** (0–100, from effective number of holdings = 1/Σw²), top-holding and top-3 weights.
- **Portfolio checks**: rule-based alerts (single position > 25%, top-3 > 60%, < 5 holdings, sector > 40%,
  no debt, no / too much gold, holdings down ≥ 20%) alongside the AI risk flags.
- **Winners & laggards** and **portfolio weight** on every holding card.

### P3 — Plan & act (new "Plan" tab; Account moves to the top bar)
- **Rebalancing planner**: target Equity/Debt/Gold mix, 5% drift band, "Buy & sell" or tax-smart
  "Top-up only" (minimum fresh investment to reach target without selling).
- **SIP calculator** with annual step-up and year-by-year growth chart.
- **Goal planner**: inflation-adjusted target, required monthly SIP or lump sum, optionally counting the current portfolio.
- **Tax-loss harvesting candidates** with current Indian set-off rules.

### P4 — Privacy & sharing
- **Hide amounts** (top-bar toggle, persisted) masks every ₹ value and quantity.
- **Block screenshots** (`FLAG_SECURE`) toggle.
- **Export holdings CSV** via the system file picker (RFC 4180, spreadsheet-formula-injection safe).
- **Share summary** text via the share sheet (amounts omitted while hidden).
- **Test connection** button for the backend URL.

### Content fixes
- ELSS / P&L / Gold lessons updated for current tax rules and SGB status; new **Tax-Loss Harvesting** lesson,
  suggested when the portfolio has unrealised losses.

## Testing
- JUnit: insights, allocation rounding, rebalancer, SIP/goal maths (checked against the ₹11.6 lakh Learn example),
  CSV escaping, share text, JSON store, and the upload → poll → persist → resume flow with virtual time.
- Paparazzi screenshots for every screen including Plan and privacy mode.
- `assembleDebug` and `assembleRelease` (R8) must pass.

## Not in scope (needs backend work)
Transaction-level data for XIRR and capital-gains statements; live prices / alerts; MF overlap; push notifications
when analysis completes (needs a server push channel or WorkManager polling).
