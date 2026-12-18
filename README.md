# TenaGuide — Offline-First & Voice-Enabled Clinical Decision Support

A reference clinical decision-support and digital-health interoperability system tailored for **Community Health Workers / Health Extension Workers (HEWs)** in low-connectivity settings, inspired by Last Mile Health’s **HEP Assist** (IDinsight `ask-a-question` RAG pattern) and **Extension Essentials** (OppiaMobile / DHIS2 ecosystem).

## Architecture

```mermaid
flowchart LR
    subgraph Android["Native Kotlin Android App (Offline-First)"]
        UI["Material 3 Chat UI\n(EN / አማ Toggle + Mic + TTS)"]
        ROOM["Room SQLite\n(Pending Queue + History)"]
        WM["WorkManager\n(Auto-Sync on Network)"]
        UI --> ROOM --> WM
    end

    subgraph Cloud["Backend & Reverse Proxy (AWS EC2 / Local)"]
        NGINX["Nginx\n(SSE proxy_buffering off)"]
        API["FastAPI Service\n(/v1/ask, /v1/ask/stream, /v1/voice/ask)"]
        SAFETY["Clinical Safety Guardrails\n(Pre-LLM Red-Flag Triage + Refusal)"]
        RAG["Guideline RAG\n(Ollama nomic-embed-text + Lexical Fallback)"]
        LLM["LLM & Voice\n(gemma2:2b / gemma4:e4b + whisper.cpp + edge-tts)"]
        NGINX --> API --> SAFETY --> RAG --> LLM
    end

    subgraph Interop["National Health & LMS Interop"]
        DHIS2["CommCare / Oppia -> DHIS2 Bridge\n(/api/dataValueSets + SQLite Idempotency)"]
        S3["AWS S3 Backups\n(mysqldump + SHA-256 Verify)"]
    end

    WM -->|"HTTPS / USB Tunnel"| NGINX
    API --> DHIS2
    API --> S3
```

## Components

- **`backend/` (FastAPI + Python 3.12):**
  - `app/safety.py`: Deterministic pre-LLM clinical red-flag triage (maternal preeclampsia/bleeding, IMCI danger signs, acute stroke FAST, hypertensive crisis, DKA) and prompt-injection / out-of-scope refusal.
  - `app/rag.py`: Guideline chunk indexer over `data/guidelines/*.md` (`ANC-1..3`, `IMCI-1..3`, `NCD-1..3`) using Ollama `nomic-embed-text` with an offline lexical fallback.
  - `app/llm.py`: Routes `en` → `gemma2:2b` and `am` → `gemma4:e4b` (`think: false`, Amharic Ge'ez output + localized urgent referral alerts), with extractive fallback.
  - `app/voice.py`: `whisper.cpp` (`whisper-cli` + `ffmpeg` 16 kHz WAV conversion) / `faster-whisper` ASR and `edge-tts` (`en-US-JennyNeural`, `am-ET-MekdesNeural`) MP3 synthesis with Markdown stripping.
  - `app/main.py`: `/health`, `/metrics` (Prometheus), `/v1/guidelines`, `/v1/ask`, `/v1/ask/stream` (SSE), and `/v1/voice/ask`.
  - `tests/`: **16/16 `pytest` tests** covering clinical red-flag escalation, guideline citations, prompt-injection refusal, SSE streaming, mocked voice ASR/TTS, and DHIS2 bridge idempotency.
- **`android/` (Native Kotlin):**
  - Material 3 Gemini-style conversational UI with `SharedPreferences` (`EN` / `አማ` persistence), adaptive vector icon, and Android 12+ `SplashScreen` API.
  - `Room` (`ClinicalQueryEntity`, `CdssDatabase`) + `WorkManager` (`SyncPendingQueriesWorker`) + `OkHttp` (`CdssApiClient`) + `MediaRecorder` / `MediaPlayer` for offline-first text and voice sync.
- **`interop/` (`dhis2_bridge.py`):**
  - Aggregates CommCare/eCHIS form submissions and OppiaMobile completions into DHIS2 `/api/dataValueSets` payloads with SQLite `SHA-256` idempotency.
- **`deploy/`:**
  - Production `Dockerfile`, `docker-compose.prod.yml`, `nginx.conf` (SSE-ready), `backup_restore.sh` (MySQL/S3 + SHA-256 verification), and `MIGRATION_RUNBOOK.md` (AWS & FMoH on-prem migration/rollback).

## Quick Start

```bash
# 1. Backend
cd backend
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8090

# 2. Run all 16 clinical safety & DHIS2 bridge tests
.venv/bin/pytest -v

# 3. Android unit tests & debug APK
cd ../android
./gradlew testDebugUnitTest assembleDebug
```
