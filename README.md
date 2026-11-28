# Portfolio-SenseAI

Production-grade asynchronous FastAPI service for parsing portfolio statements (PDF, Excel, Word), redacting sensitive data, and generating sentiment-driven portfolio analysis using a cloud LLM.

## Architecture

- **Web Layer:** FastAPI (`app/main.py`)
- **Worker Layer:** ARQ (`app/worker.py`)
- **Queue/Storage:** Redis
- **Parsing Engine:** `pypdf`, `openpyxl`, `python-docx`
- **Intelligence:** Cloud LLM endpoint (Gemini/Groq compatible) with fallback mode

## Run locally

```bash
pip install -r requirements.txt
export REDIS_URL=redis://localhost:6379
uvicorn app.main:app --reload
```

Start worker:

```bash
arq app.worker.WorkerSettings
```

## API

- `POST /analyze` — upload `.pdf`, `.xlsx`, or `.docx`
- `GET /jobs/{job_id}` — poll asynchronous job status
- `GET /health` — health check

## Android app

A native Android 16+ client (Kotlin, Jetpack Compose, Material 3, dark/violet theme) lives in [`android/`](android/README.md). It uses the same `/analyze` and `/jobs/{job_id}` endpoints as the web dashboard.

## Deployment

Production is a single Render web service (`Portfolio-SenseAI`) that also runs the queue worker
(`RUN_WORKER_IN_PROCESS=true`), backed by a free Render Key Value instance (`portfoliosense-queue`).
The AI model is NVIDIA Nemotron via NVIDIA's OpenAI-compatible API.

GitHub Actions (`.github/workflows/deploy.yml`) is the only deploy path: every PR and push runs the
backend tests; pushes to `main` then sync runtime config and the `NVIDIA_API_KEY` secret to Render,
deploy the tested commit, and smoke-test `/health`, the queue and a real AI analysis. Repository
secrets required: `NVIDIA_API_KEY`, `RENDER_API_KEY`. A second workflow (`keep-alive.yml`) pings
`/health` every 10 minutes so the free instance doesn't sleep; it restarts itself every ~6 hours
rather than relying on GitHub's scheduler.

## How analysis works

All figures (P&L, weights, totals, concentration, asset and sector mix, rule-based risk flags) are
computed deterministically in `app/metrics.py`. The AI model receives them as facts and only provides
judgement: sentiment, diagnosis, risks and BUY/SELL/HOLD decisions with reasons. Any number the
model writes is removed, and exact figures are attached by code.


`render.yaml` describes the alternative split layout (web + separate `arq` worker + Redis). Render background workers need a paid plan; with it, drop `RUN_WORKER_IN_PROCESS` and run the worker service instead.
