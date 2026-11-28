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

Unit tests (domain mapping, filters, formatting, API JSON decoding):

```bash
cd android && ./gradlew testDebugUnitTest
```

Screenshot tests ([Paparazzi](https://github.com/cashapp/paparazzi), no emulator needed) render every screen
with sample data; reference images live in `app/src/test/snapshots/images/`:

```bash
cd android && ./gradlew verifyPaparazziDebug   # compare against references
cd android && ./gradlew recordPaparazziDebug   # re-record after intentional UI changes
```

## Screens

Feature parity with the web dashboard (`app/static`):

| Screen | What it does |
|---|---|
| **Dashboard** | Statement upload (multi-select PDF/XLSX/DOCX), recent activity, health-score gauge, asset allocation & transparency donuts, AI investment pulse + confidence, actionable suggestions with **Analyze & Suggest** re-run, analysis transparency / data verifiers, risk flags, holdings preview, detailed BUY/SELL/HOLD recommendations |
| **Holdings** | Summary KPIs (invested, current, P&L, counts), search by name/ISIN/category, Stocks/Mutual Funds filter, 7 sort orders, per-holding cards with quantity, invested, current, P&L and P&L % |
| **Markets** | Index tiles, sector YTD diverging bars, top gainers/losers, FII/DII net flow chart (illustrative data, same as web) |
| **Account** | Profile & statement stats, portfolio summary, AI provider, statement history, data & privacy notes, backend URL setting |
| **Learn** | Eight expandable lessons; after an analysis, personalised topic chips (same heuristics as web) that jump to and expand the matching lesson |

The top bar's search jumps to Holdings with the query applied, like the web global search.

## Architecture

```
app/src/main/java/com/portfoliosense/ai/
├── MainActivity.kt          edge-to-edge, sets the theme
├── data/                    API models (mirror app/schemas.py) + OkHttp client
├── domain/                  Android-free logic: analysisToState port, holdings query,
│                            learn personalisation, formatting, static market data
└── ui/
    ├── PortfolioViewModel   upload → POST /analyze → poll GET /jobs/{id} every 2 s (max 60)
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
- **Privacy**: statements are read into memory, sent once, never written to disk; app data is excluded from
  cloud backup and device transfer.
