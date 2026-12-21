# TenaGuide — Offline-First & Voice-Enabled Clinical Decision Support

A reference clinical decision-support and digital-health interoperability system tailored for **Community Health Workers / Health Extension Workers (HEWs)** in low-connectivity settings, inspired by Last Mile Health’s **HEP Assist** (IDinsight `ask-a-question` RAG pattern) and **Extension Essentials** (OppiaMobile / DHIS2 ecosystem).

## App Preview (Offline on 2 GB RAM Android 16)

> Languages are switched via a compact **5-language picker (`EN ▾` / `አማ ▾` / `OM ▾` / `TI ▾` / `SO ▾`)** in the top bar (no single-language toggle).

| Live Demo (Samsung) | Welcome & Voice Composer | Amharic (`አማ`) Urgent Alert | Afaan Oromoo (`OM`) Alert | Conversation Drawer |
|---|---|---|---|---|
| ![Demo](docs/assets/tenaguide_demo.gif) | ![Welcome](docs/assets/tenaguide_composer_mic.png) | ![Amharic](docs/assets/tenaguide_full_amharic_offline.png) | ![Oromo](docs/assets/tenaguide_oromo_offline.png) | ![Drawer](docs/assets/tenaguide_drawer_populated.png) |

## Architecture

```mermaid
flowchart LR
    subgraph Android["Native Kotlin Android App (Offline-First)"]
        UI["Material 3 Chat UI\n(EN/AM/OM/TI/SO + Drawer + Mic + TTS)"]
        ROOM["Room SQLite v3\n(Conversations + Pending Queue)"]
        WM["WorkManager\n(Auto-Sync on Network)"]
        UI --> ROOM --> WM
    end

    subgraph Cloud["Backend & Reverse Proxy (AWS EC2 / Local)"]
        NGINX["Nginx\n(SSE proxy_buffering off)"]
        API["FastAPI Service\n(/v1/ask, /v1/ask/stream, /v1/voice/ask)"]
        SAFETY["Clinical Safety Guardrails\n(Pre-LLM Red-Flag Triage + Refusal)"]
        RAG["Guideline RAG\n(Ollama nomic-embed-text + Lexical Fallback)"]
        LLM["LLM & Voice\n(tenaguide-270m GGUF / gemma4:e4b + whisper.cpp + edge-tts)"]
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
  - `app/llm.py`: Hybrid routing — when `CDSS_USE_LLAMA_SERVER=true`, English (`en`) uses the distilled **`tenaguide-270m-q4_k_m.gguf`** (`llama-server` + GBNF `json_schema`); `am`, `om`, `ti`, and `so` route to `gemma4:e4b` (`think: false`, localized urgent referral alerts), with extractive fallback.
  - `app/voice.py`: `whisper.cpp` (`whisper-cli` + `ffmpeg` 16 kHz WAV conversion) / `faster-whisper` ASR and `edge-tts` (`en-US-JennyNeural`, `am-ET-MekdesNeural`) MP3 synthesis with Markdown stripping.
  - `app/main.py`: `/health`, `/metrics` (Prometheus), `/v1/guidelines`, `/v1/ask`, `/v1/ask/stream` (SSE), and `/v1/voice/ask`.
  - `tests/`: **18/18 `pytest` tests** covering clinical red-flag escalation, negated findings & educational definitions, guideline citations, prompt-injection refusal, SSE streaming, mocked voice ASR/TTS, and DHIS2 bridge idempotency.
- **`android/` (Native Kotlin):**
  - Gemini-inspired dark navy (`#0F2942`) Material 3 UI with borderless editorial responses, slide-out navigation drawer (`+ New chat`, `Recent` threads, `Sync pending queue`), dynamic **Mic ↔ Send (`↑`)** composer toggle, adaptive vector icon, and Android 12+ `SplashScreen` API.
  - **5-language picker (`EN`, `አማ`, `OM`, `TI`, `SO`)** persisted in `SharedPreferences` with instant zero-backend offline answers (`LocalSafetyGuard.kt`, `LocalGuidelineStore.kt`, `LanguagePacks.kt`) and bundled `assets/guidelines/*.md`.
  - `Room` v3 (`ClinicalQueryEntity`, explicit `MIGRATION_2_3`, per-conversation tracking) + `WorkManager` (`SyncPendingQueriesWorker` preserving verified offline alerts on sync errors) + `OkHttp` + `MediaRecorder` / `MediaPlayer` + offline `TextToSpeech` cleanup with `Stop` toggle and `onPause()` / lock-screen stop.
- **`distill/` (Edge Model Distillation):**
  - `build_dataset.py`: Safety-verified bilingual (EN/AM) JSONL builder with optional local Ollama teacher enrichment (`gemma4:e2b`, `"think": false`).
  - `train_gemma_270m.py` & `tenaguide_gemma3_270m_distill.ipynb`: Colab T4-ready LoRA/QLoRA SFT script (`fp32` fallback on T4 `sm_75`), SentencePiece tokenizer restore, GGUF `Q4_K_M` export, and Google Drive save.
  - `benchmark.py`: Evaluates JSON validity, urgency accuracy, red-flag recall, citation match, and latency (`--mode mock | ollama | openai --json-schema`).
- **`interop/` (`dhis2_bridge.py`):**
  - Aggregates CommCare/eCHIS form submissions and OppiaMobile completions into DHIS2 `/api/dataValueSets` payloads with SQLite `SHA-256` idempotency.
- **`deploy/`:**
  - Production `Dockerfile`, `docker-compose.prod.yml`, `nginx.conf` (SSE-ready), `backup_restore.sh` (MySQL/S3 + SHA-256 verification), and `MIGRATION_RUNBOOK.md` (AWS & FMoH on-prem migration/rollback).

## CI Clinical-Safety Harness & Edge Benchmark (`tenaguide-270m-q4_k_m.gguf`)

> **Clinical Governance Note:** The numbers below come from a **reproducible CI clinical-safety harness** built on a compact **9-case WHO-derived seed evaluation set** (`5` urgent, `4` non-urgent/out-of-scope) — designed to gate regressions and scale cleanly to **clinician-audited FMoH/MERL benchmarks**. This is **not** clinical validation from 9 examples.

Distilled **`google/gemma-3-270m-it`** on a Colab **Tesla T4** (`fp32`, 6 epochs, `43–52 s`, `loss 3.58 → 1.53`) and quantized via `llama.cpp` (`511.46 MiB f16 → 235.16 MiB Q4_K_M`, **`241 MB` on disk**), evaluated with `llama-server -c 512` and GBNF `json_schema` decoding:

| Metric | Baseline `gemma-3-270m-it` | **Distilled `tenaguide-270m-q4_k_m.gguf` (GBNF)** | `gemma2:2b` (Ollama) |
|---|---:|---:|---:|
| **Model size** | ~536 MB (`fp16`) | **`241 MB`** (`Q4_K_M`) | `~1.6 GB` (`Q4_0`) |
| **Runtime RSS (`-c 512`)** | — | **`~397 MB`** (fits 2 GB phones) | too large for 2 GB |
| **JSON validity** | `4/9` (`44.4%`) | **`9/9` (`100.0%`)** | `9/9` (`100.0%`) |
| **Urgency accuracy** | `2/9` (`22.2%`) | `5/9` (`55.6%`) | `7/9` (`77.8%`) |
| **Red-flag recall** | `0/5` (`0.0%`) | **`5/5` (`100.0%`)** | `5/5` (`100.0%`) |
| **Citation match** | `0/9` (`0.0%`) | **`8/9` (`88.9%`)** | `8/9` (`88.9%`) |
| **Latency (p50 / p95)** | `4749.6 ms` | **`389.6 ms / 694.8 ms` (5.1× faster)** | `1980.5 ms / 4385.2 ms` |

- **Live 2 GB RAM Android 16 (`Medium_Phone`) footprint:** **`57.8–78.6 MB` app `TOTAL PSS`** + `~397 MB` model RSS ≈ **`~455–475 MB` total**; live `/v1/ask` responded in **`418.6 ms`** (`model_used: "tenaguide-270m"`).
- **Companion OppiaMobile / Moodle 5 Lab:** Verified `HEW Hypertension Screening` (`hhs-01`) publishing and offline tracker sync across `django-oppia`, Moodle 5 (PostgreSQL 17 / PHP 8.4), and `oppia-mobile-android` — resolving 4 compatibility bugs in `block_oppia_mobile_export` (`lib.php`, `activity/quiz.php`, `publish/course.php`).
- **One-Command Cloud / On-Prem Bring-Up:** For cost control when the demo EC2 instance is stopped, the full stack starts locally or on any Linux host via `docker compose -f deploy/docker-compose.prod.yml up -d --build` (see [deploy/MIGRATION_RUNBOOK.md](deploy/MIGRATION_RUNBOOK.md)).
- **License & clinical disclaimer:** Derivative Gemma models remain subject to the Gemma Terms of Use (`ai.google.dev/gemma/terms`). The bundled 9 guideline sections and `AM/OM/TI/SO` packs are prototype WHO-based reference summaries — replace with clinician-approved FMoH HEP/ICCM manuals and reviewed translations before any real patient use.

## Documentation

| Document | Audience |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Engineers — data flow, safety floor, 2 GB RAM budget, Room migrations |
| [docs/API_REFERENCE.md](docs/API_REFERENCE.md) | Backend / Integrators — env vars, REST, SSE, and voice endpoints |
| [docs/HEW_FIELD_GUIDE.md](docs/HEW_FIELD_GUIDE.md) | TOT / HEWs — languages, offline badges, voice, audio stop, troubleshooting |
| [distill/README.md](distill/README.md) | ML Engineers — Gemma 3 270M distillation & GGUF quantization |
| [deploy/MIGRATION_RUNBOOK.md](deploy/MIGRATION_RUNBOOK.md) | DevOps — AWS EC2/S3 & FMoH on-prem migration/rollback |

## Quick Start

```bash
# 1. Backend (hybrid: distilled 270M GGUF for EN, gemma4:e4b for AM/OM/TI/SO)
cd backend
CDSS_USE_LLAMA_SERVER=true CDSS_USE_OLLAMA=true .venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8090

# 2. Run all 18 clinical safety & DHIS2 bridge tests
.venv/bin/pytest -v

# 3. Android unit tests & debug APK
cd ../android
./gradlew testDebugUnitTest assembleDebug
```
