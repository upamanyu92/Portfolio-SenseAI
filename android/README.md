# PortfolioSense AI — Android

Native Android client for the PortfolioSense AI backend, built with **Kotlin, Jetpack Compose and Material 3**.
Dark theme with a violet accent, adaptive dashboard layout, Android 16+ only.

## Requirements

| | |
|---|---|
| Android | **16 (API 36)** and newer — `minSdk = targetSdk = compileSdk = 36` |
| Toolchain | Android Studio with AGP 8.13.2 support, JDK 17+, Android SDK Platform 36 |
| Build | Gradle 8.14.3 (wrapper), AGP 8.13.2, Kotlin 2.2.20, Compose BOM 2025.09.00 |

## Run it

1. Start the backend (from the repo root): Redis, `uvicorn app.main:app --reload`, `arq app.worker.WorkerSettings`.
2. Open `android/` in Android Studio and run the `app` configuration on an API 36 emulator, or:

```bash
cd android && ./gradlew installDebug
```

The app talks to `http://10.0.2.2:8000` by default (the host machine as seen from the emulator).
On a physical device or for a deployed backend, change it in **Account → Server Connection**.
Cleartext HTTP is only permitted for `10.0.2.2`, `localhost` and `127.0.0.1`
(`res/xml/network_security_config.xml`); use HTTPS for anything else.

Unit tests (domain maths and insights, CSV, JSON store, upload/poll/resume flow with virtual time,
API JSON decoding):

```bash
cd android && ./gradlew testDebugUnitTest
```

CI (`.github/workflows/android.yml`) runs the unit and screenshot tests and builds both APKs on every
commit to `main`; download the APKs from the run's **Artifacts** section.

Screenshot tests ([Paparazzi](https://github.com/cashapp/paparazzi), no emulator needed) render every screen
with sample data; reference images live in `app/src/test/snapshots/images/`:

```bash
cd android && ./gradlew verifyPaparazziDebug   # compare against references
cd android && ./gradlew recordPaparazziDebug   # re-record after intentional UI changes
```

## Screens

Everything from the web dashboard (`app/static`), plus on-device insights, planning tools and privacy controls
(see [`docs/ENHANCEMENTS.md`](docs/ENHANCEMENTS.md) for the rationale):

| Screen | What it does |
|---|---|
| **Dashboard** | Portfolio value with P&L and change since the last analysis (sparkline), AI sentiment gauge (with an honest "baseline" state in offline mode), diversification score, on-device portfolio checks, value-weighted holdings allocation and asset-class mix (Equity / Debt / Gold), winners & laggards, AI pulse + confidence, suggestions with **Analyze & Suggest**, analysis transparency, AI risk flags, holdings preview, BUY/SELL/HOLD recommendations, statement upload and history |
| **Holdings** | Summary KPIs, search by name/ISIN/category, Stocks/Mutual Funds filter, 7 sort orders, per-holding cards with portfolio weight, P&L and P&L %; **export CSV** and **share summary** |
| **Plan** | Rebalancing planner (target mix, 5% drift band, *Buy & sell* or tax-smart *Top-up only*), SIP calculator with step-up and growth chart, inflation-adjusted goal planner (optionally counting your portfolio), tax-loss harvesting candidates |
| **Markets** | Index tiles, sector YTD diverging bars, top gainers/losers, FII/DII net flow chart (illustrative data, same as web) |
| **Learn** | Nine lessons (tax content current as of FY 2025-26), personalised topic chips after an analysis |
| **Account** (top bar) | Profile & portfolio summary, statement history, privacy switches, backend URL with **Test connection**, saved-data overview and **Clear saved data** |

Top bar: **hide amounts** (masks every ₹ value and quantity, persisted), global search (jumps to Holdings), Account.

## Architecture

```
app/src/main/java/com/portfoliosense/ai/
├── MainActivity.kt          edge-to-edge, sets the theme
├── data/                    API models (mirror app/schemas.py), OkHttp client,
│                            AnalysisCoordinator (upload → poll → persist → resume),
│                            JsonFilePortfolioStore (app-private, atomic writes)
├── domain/                  Android-free logic: analysisToState port, insights engine,
│                            SIP/goal/rebalance maths, CSV + share text, holdings query,
│                            learn personalisation, formatting, static market data
└── ui/
    ├── PortfolioViewModel   settings + UI state over the coordinator
    ├── PortfolioSenseRoot   NavigationSuiteScaffold (bottom bar on phones, rail on tablets)
    ├── theme/               Material 3 dark color scheme, violet ramp, finance tokens
    ├── components/          cards, gauge, donut/bar charts, badges, upload card
    └── screens/             Dashboard, Holdings, Markets, Account, Learn
```

- **Contract**: the backend returns domain data only; the app derives charts and recommendations on-device
  (`domain/PortfolioMapper.kt` is a line-for-line port of `analysisToState()` in `app/static/app.js`).
  If you change `AnalysisResult` or job status values, update `data/ApiModels.kt` and the mapper too.
- **Layout**: every screen is a lazy adaptive grid (`minSize = 340.dp`) — one column on phones,
  two or three dashboard columns on foldables and tablets.
- **Theme**: dark-only, dynamic color intentionally off so the violet brand is consistent.
  Gain/loss/hold/warn colors and the chart palette live in `FinanceColors` (`PortfolioTheme.finance`).
- **Persistence**: the last analysis, upload history and up to 60 analysis snapshots are saved to
  `files/portfolio.json`; statements themselves are never written to disk. Jobs that were running when the
  app was killed resume polling on the next launch; `not_found` (expired job) stops polling.
- **Insights**: weights use current value (falling back to invested). Asset classes are inferred from
  name + category (gold, debt keywords; everything else equity). Thresholds live in `PortfolioInsights`.
- **Privacy**: app data is excluded from cloud backup and device transfer; optional `FLAG_SECURE`;
  CSV export guards against spreadsheet formula injection.

## Release versioning

`versionCode` defaults to the value in `app/build.gradle.kts` and can be overridden per build, for example `./gradlew bundleRelease -PversionCode=3`. Play rejects an upload whose `versionCode` is not higher than the last one, so bump it (in the file or on the command line) for every upload. The **Release bundle (Google Play)** workflow does this for you (run number + 100) and signs the bundle; see [RELEASE.md](RELEASE.md).
