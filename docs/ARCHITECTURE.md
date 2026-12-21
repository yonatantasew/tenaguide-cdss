# TenaGuide Architecture

## Design Goals
1. **Safety first:** Red-flag referral gating is deterministic code (`safety.py` / `LocalSafetyGuard.kt`), never delegated solely to an LLM.
2. **Offline-first for rural Ethiopia:** Health Extension Workers (HEWs) get immediate clinical guidance with zero connectivity across 5 languages (`en`, `am`, `om`, `ti`, `so`).
3. **Low-RAM Android friendly:** App UI + local retrieval run comfortably on **2 GB RAM** devices, and the distilled `tenaguide-270m-q4_k_m.gguf` model fits inside a ~455 MB combined budget.
4. **Interoperable:** Bridges CommCare/eCHIS and OppiaMobile data into DHIS2 (`/api/dataValueSets`) with SQLite SHA-256 idempotency.

## Request & Data Flow

```mermaid
flowchart TD
    Q["HEW submits text or voice query"] --> MODE{"Online?"}
    MODE -- "Text (always local first)" --> LOCAL["LocalSafetyGuard + LocalGuidelineStore + LanguagePacks"]
    LOCAL --> ROOM["Room SQLite v3 (conversationId, status=pending)"]
    ROOM --> UI["Instant UI card (OFFLINE · URGENT / ROUTINE)"]
    ROOM --> WM["WorkManager (NetworkType.CONNECTED)"]
    MODE -- "Voice (Mic tap)" --> REC["MediaRecorder .m4a → Room pending"]
    REC --> WM

    WM --> API["FastAPI (/v1/ask or /v1/voice/ask)"]
    API --> SAFE["safety.py (negation-aware red-flag & refusal guard)"]
    SAFE --> RAG["rag.py (Ollama nomic-embed-text or lexical fallback)"]
    RAG --> ROUTE{"language == 'en'?"}
    ROUTE -- "Yes & CDSS_USE_LLAMA_SERVER=true" --> GG["llama-server (tenaguide-270m-q4_k_m.gguf, GBNF JSON)"]
    ROUTE -- "No (am/om/ti/so)" --> OLL["Ollama gemma4:e4b (think: false, localized alert)"]
    GG --> SYNC["Room updated (status=synced + optional MP3)"]
    OLL --> SYNC
```

## Safety & Conflict Handling
- **Deterministic floor:** Explicit danger signs escalate to `urgent_referral` with localized mandatory prefixes (`en`, `am`, `om`, `ti`, `so`). Explicitly negated phrases (e.g., `"no chest indrawing"`) and pure acronym definition questions (e.g., `"What does the FAST acronym stand for?"`) are sanitized so they do not false-escalate.
- **Prompt injection & scope refusal:** Requests attempting instruction overrides or off-topic queries return `out_of_scope` (`guardrail-refusal`) with zero citations.
- **Sync error preservation:** If a `4xx` HTTP error occurs when a verified offline answer already exists, `SyncPendingQueriesWorker` preserves the offline clinical answer instead of replacing it with a raw error string.
- **Non-English preservation:** If the backend falls back to English extractive text for a non-English urgent referral, the Android worker retains the localized offline alert.

## Memory Budget (2 GB RAM Android Target)

| Component | Measured Footprint | Notes |
|---|---:|---|
| Android app idle (`TOTAL PSS`) | `53.5 MB` | Room v3 + Material 3 UI + 6 KB guidelines |
| Android app active (`TOTAL PSS`) | `57.8–78.6 MB` | Verified on `Medium_Phone` (1970 MB total, Android 16) |
| `tenaguide-270m-q4_k_m.gguf` (`-c 512`) | `~397 MB` RSS | `241 MB` file size (`Q4_K_M`, 235.16 MiB) |
| **Combined budget** | **`~455–475 MB`** | Safe margin inside a 2 GB RAM phone |

## Data Persistence & Migrations
- **Database:** `clinical_voice_cdss.db` (Room v3, `clinical_queries` table).
- **Migrations:** Explicit `MIGRATION_2_3` adds `conversationId TEXT NOT NULL DEFAULT 'default'` without destroying existing conversation history.
- **Preferences:** `hep_assist_prefs` (`language_code`, `lang_am` backward-compat flag, `active_conversation_id`).

## Related Docs
- [API Reference](API_REFERENCE.md)
- [HEW Field & TOT Guide](HEW_FIELD_GUIDE.md)
- [Edge Model Distillation](../distill/README.md)
- [AWS & FMoH Migration Runbook](../deploy/MIGRATION_RUNBOOK.md)
