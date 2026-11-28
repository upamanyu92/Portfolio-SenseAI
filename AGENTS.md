# AGENTS.md

## Big picture
- `app/main.py` is both the FastAPI API and the static site host. `/` serves `app/static/index.html`; `/static` serves the dashboard assets.
- The request path is intentionally thin: `POST /analyze` validates the extension, reads the upload into memory, and enqueues `process_holding_statement` in Redis-backed ARQ. Do not move parsing/analysis into the request handler.
- The async job flow is `app/main.py` → Redis/ARQ → `app/worker.py` → `app/parser.py` → `app/analyzer.py` → `app/schemas.py` response shape.
- `GET /jobs/{job_id}` returns either ARQ job status or the final analysis payload. The frontend in `app/static/app.js` polls this endpoint every 2s and expects statuses like `queued`, `in_progress`, `complete`, `failed`.
- Redis is a hard dependency for queue-backed endpoints: when `REDIS_URL` is missing or unreachable, `app/main.py` returns HTTP 503 for `/analyze` and `/jobs/{job_id}`.

## Android client
- `android/` is a standalone Gradle project (Kotlin, Jetpack Compose, Material 3, `minSdk = 36`). It consumes the same `/analyze` + `/jobs/{job_id}` contract as `app/static/app.js`.
- `android/app/src/main/java/com/portfoliosense/ai/data/ApiModels.kt` mirrors `app/schemas.py`, and `domain/PortfolioMapper.kt` ports `analysisToState()`. Changing response fields or job status values means updating both web and Android clients.
- Domain/data packages are Android-free and unit-tested with JUnit (`cd android && ./gradlew testDebugUnitTest`). All UI colors come from `ui/theme` (dark-only, violet accent); don't hardcode colors in screens.
- Deliberate differences from the web client: allocation and the asset-class donut are value-weighted when holdings carry values (web uses an equal split / static sample), and the Android poller treats `not_found` as terminal. Upload/poll logic lives in `data/AnalysisCoordinator.kt` (tested with virtual time), not in the ViewModel.
- Show rupee amounts through `ui/components/Privacy.kt` (`money()`, `quantity()`) so "Hide amounts" masks them; never call `Format.inr` directly in screens.
- Screenshot tests: `./gradlew verifyPaparazziDebug`; re-record with `recordPaparazziDebug` after intentional UI changes.
- CI: `.github/workflows/android.yml` runs unit tests, screenshot verification and debug/release builds on every push to `main` (and PRs touching `android/`), uploading the APKs as run artifacts. Android-only commits don't trigger the backend deploy.

## Parsing and analysis pipeline
- Supported upload types are exactly `.pdf`, `.xlsx`, and `.docx` (`ALLOWED_EXTENSIONS` in `app/main.py`, branching in `app/parser.py`). Unsupported extensions currently return `""` from `extract_text`.
- `app/worker.py` keeps the pipeline simple: `extract_text(...)` + `extract_holdings(...)` → `sanitize_data(...)` → `await get_portfolio_analysis(...)`, then merges `analysis["holdings"] = holdings` and forces `gc.collect()`. Keep long-running or memory-heavy work here.
- `extract_holdings()` in `app/parser.py` only operates on `.xlsx` files (returns `[]` for other types). It auto-detects `instrument_type` as `"mutual_fund"` when headers include `scheme name` or `folio no`; otherwise defaults to `"stock"`. Recognized header aliases are defined inline in `extract_holdings()`.
- **Code computes, the AI decides.** `app/metrics.py` computes every figure deterministically: per-holding P&L, P&L %, weights, totals, concentration, asset-class and sector mix (sector only for known large-cap symbols), and rule-based risk flags with exact numbers. The LLM receives these as an authoritative `PORTFOLIO FACTS` block and is told not to calculate or write numbers; it returns judgement only (`sentiment_score`, `confidence_score`, `logic_breakdown`, `suggested_move`, `portfolio_diagnosis`, qualitative `risk_flags`, `top_actions`). `_finalize()` in `app/analyzer.py` then strips any percentage/₹ figures from model text, puts rule-based flags first, appends exact holding figures to matched actions, and sets `tickers`, `data_verifier` and `metrics` deterministically. Every provider path and the fallback go through `_finalize()`. Don't ask the model to compute anything new; add it to `app/metrics.py` with a test instead.
- `sanitize_data()` in `app/analyzer.py` redacts PAN numbers and 10–12 digit phone/ID values before any cloud call. Preserve this pre-LLM sanitization step when changing prompts or provider logic.
- Cloud analysis is optional. If `CLOUD_LLM_ENDPOINT` or `CLOUD_LLM_API_KEY` is absent (and no Anthropic/Ollama config), the code deliberately falls back to `_fallback_analysis()`. Invalid or malformed provider responses also fall back.
- Three provider modes exist; `provider` is set accordingly so the UI/API can distinguish:
  - `"cloud"` — generic OpenAI-compatible endpoint (`CLOUD_LLM_ENDPOINT` + `CLOUD_LLM_API_KEY`; default model `gemini-1.5-flash`). Response shape must be `{"analysis": {...}}` or inline JSON.
  - `"cloud"` (Anthropic) — activated when `ANTHROPIC_API_KEY` is set and `anthropic.com` appears in endpoint (or no endpoint given). Uses `/v1/messages` format with `content[].text` blocks; default model `claude-3-5-sonnet-latest`.
  - `"ollama"` — activated when `CLOUD_LLM_ENDPOINT` contains `"11434"` or `"ollama"` (no API key required). Uses `/api/generate` with `{"response": "..."}` shape; default model `gemma3:4b`.
  - `"cloud"` (OpenAI-compatible) — activated when `CLOUD_LLM_ENDPOINT` ends in `/chat/completions` or is an SDK-style `/v1` base URL (e.g. NVIDIA NIM `https://integrate.api.nvidia.com/v1`, production's Nemotron). Sends `messages`, reads `choices[0].message.content` (ignores `reasoning_content`, strips `<think>` blocks). `CLOUD_LLM_ENABLE_THINKING` adds Nemotron's `chat_template_kwargs` only when set, because strict OpenAI-compatible servers reject unknown fields.
  - `"fallback"` — regex-based, no network call. This is a real product behavior, not just a test helper.
- `_extract_analysis_payload()` handles both the legacy `{"analysis": {...}}` cloud shape and Anthropic `content[{type:"text"}]` blocks. `_parse_json_from_text_block()` recovers JSON wrapped in markdown/code fences.
- Keep `AnalysisResult` in `app/schemas.py` aligned with analyzer output: `provider`, `tickers`, `sentiment_score`, `confidence_score`, `logic_breakdown`, `data_verifier`, `suggested_move`, `holdings`, plus optional `portfolio_diagnosis`, `risk_flags`, `top_actions` and `metrics` (exact figures; FastAPI's response model drops fields missing from the schema). The `Holding` model fields are: `name`, `instrument_type`, `quantity`, `isin` (opt), `category` (opt), `invested_value` (opt), `current_value` (opt), `source` (opt).

## Frontend/API contract
- `app/static/app.js` converts backend analysis into dashboard widgets via `analysisToState()`. The backend should return domain data only; the frontend derives charts, recommendations, and labels.
- Web layout: on desktop the shell is viewport-locked with per-column scrolling. The `@media (max-width: 900px)` block at the END of `app/static/style.css` turns that into a stacked, naturally scrolling page with a bottom tab bar (the header nav links are re-styled, not duplicated); keep it last so it wins over the page-panel rules. Charts must sit in a `.chart-box` with `responsive: true, maintainAspectRatio: false` so they never overflow a phone.
- Upload UX assumes multipart form upload to `/analyze`, then polling `/jobs/{job_id}` until `complete`; changing endpoint names or status values will break the dashboard.
- The UI ships with illustrative `DEFAULT_STATE`; successful jobs replace it. When debugging end-to-end, verify both upload and poll flows, not just `/health`.
- Keep the UI honest about what the analysis is. The dial shows the AI's `sentiment_score` (labelled "AI Sentiment", bands bullish ≥60 / neutral / bearish ≤40); it is not a portfolio-health metric. When `provider == "fallback"` the score is a fixed baseline, so both clients show "BASELINE" instead of a band. The backend never fetches news or market prices: the "based on" line is derived from the result (`analysisBasis()` in `app.js`, `PortfolioMapper.analysisBasis()` on Android), and the LLM prompt tells the model not to claim news or live data. Don't reintroduce claims the pipeline can't back.

## Developer workflows
- Local setup that works on macOS in this repo:
  `python3 -m venv .venv && source .venv/bin/activate && python -m pip install -r requirements.txt`
- Local app server:
  `export REDIS_URL=redis://localhost:6379 && uvicorn app.main:app --reload`
- Start the worker separately: `arq app.worker.WorkerSettings`
- Run tests with the built-in unittest suite (there is no pytest config in this repo): `python -m unittest discover -s tests`
- Repo-specific gotcha: importing `app.parser` or `app.analyzer` also executes `app/__init__.py`, which re-exports `app.main:app`. Test runs therefore need FastAPI/ARQ dependencies installed, even for parser-only tests.

## Deployment and env
- `.env.example` shows the core env vars: `REDIS_URL`, `CLOUD_LLM_ENDPOINT`, `CLOUD_LLM_API_KEY`, `CLOUD_LLM_MODEL`. `ANTHROPIC_API_KEY` is also supported when using the Anthropic provider.
- `app/main.py` loads `.env.local` if present, otherwise `.env` (only the first file found is read; real environment variables always win). `.env.local` is git-ignored and must never be committed — deployments build from the repo, so a committed copy would leak dev settings into production. Use it for local Ollama or dev overrides; `.env.example` has a commented Ollama block to copy.
- `render.yaml` defines three services: web (`gunicorn ... app.main:app`), worker (`arq app.worker.WorkerSettings`), and internal Redis. Keep web/worker changes compatible with that split deployment.
- Production actually runs as one free Render web service with the worker embedded (`RUN_WORKER_IN_PROCESS=true`, started in `app/main.py`'s lifespan with its own Redis pool) plus a Render Key Value instance. Worker code must stay event-loop friendly: CPU-bound parsing runs via `asyncio.to_thread` in `app/worker.py`.
- `.github/workflows/keep-alive.yml` keeps the free instance awake (Render sleeps after 15 idle minutes). It is a self-restarting chain, not a cron: each run pings `/health` every 10 minutes for ~5h40m, then starts the next run via `workflow_dispatch` (GITHUB_TOKEN with `actions: write`); a `keep-alive` concurrency group prevents overlapping chains, and a 6-hourly schedule restarts it if it breaks. GitHub's scheduler alone didn't fire reliably. Stop it by disabling the workflow. An always-on free service uses most of the workspace's 750 free instance hours a month.
- Deploys go only through `.github/workflows/deploy.yml` (Render auto-deploy is off). Non-secret runtime config lives in that workflow; the only secrets are the `NVIDIA_API_KEY` and `RENDER_API_KEY` repository secrets. Never commit keys or put them in `.env.example`, `render.yaml` or the workflow.
- `WorkerSettings.max_jobs = 1` in `app/worker.py` is intentional; if you raise concurrency, review parser memory usage and job isolation first.

## Codebase-specific guardrails
- Match the existing standard-library `unittest` style in `tests/test_parser.py` and `tests/test_analyzer.py`.
- When changing analyzer behavior, cover `cloud`, `anthropic`, `ollama`, and `fallback` paths; `tests/test_analyzer.py` mocks `httpx.AsyncClient` for cloud and Anthropic cases and tests malformed-response fallback.
- When changing parsing behavior, add fixture-free tests like the current in-memory XLSX/DOCX tests instead of checking in sample documents. The parser tests cover both `extract_text` and `extract_holdings` (stock and mutual-fund variants).
