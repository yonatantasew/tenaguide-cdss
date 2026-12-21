# TenaGuide API Reference

Base URL (local): `http://127.0.0.1:8090` (or AWS EC2 behind Nginx).

## Environment Configuration (`CDSS_` prefix)

| Variable | Default | Purpose |
|---|---|---|
| `CDSS_USE_OLLAMA` | `true` | Enable Ollama routing (`gemma4:e4b` for `am/om/ti/so`, `gemma2:2b` for `en`) |
| `CDSS_USE_LLAMA_SERVER` | `false` | Enable `llama-server` for English queries using distilled `tenaguide-270m-q4_k_m.gguf` |
| `CDSS_LLAMA_SERVER_URL` | `http://127.0.0.1:8081` | OpenAI-compatible `llama-server` base URL |
| `CDSS_LLAMA_SERVER_MODEL` | `tenaguide-270m` | Model identifier sent in `/v1/chat/completions` |
| `CDSS_OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama API endpoint |

---

## `GET /health`
Returns service status, number of loaded guideline sections, and whether Ollama is enabled.

```json
{"status": "ok", "guidelines_loaded": 9, "ollama_enabled": true}
```

## `GET /metrics`
Prometheus plaintext counters:
- `cdss_requests_total`
- `cdss_urgent_referrals_total`
- `cdss_out_of_scope_total`
- `cdss_voice_requests_total`

## `GET /v1/guidelines`
Lists all indexed guideline sections (`section_id`, `title`, `source_file`).

## `POST /v1/ask`
Synchronous clinical Q&A with deterministic safety triage, RAG retrieval, and optional TTS.

**Request (`AskRequest`):**
```json
{
  "query": "Pregnant woman at 32 weeks has severe headache and blurred vision",
  "language": "en",
  "top_k": 3,
  "include_tts": false
}
```
- `query`: string (`3..2000` chars)
- `language`: `"en" | "am" | "om" | "ti" | "so"` (default `"en"`)
- `top_k`: integer (`1..5`, default `3`)
- `include_tts`: boolean (default `false`)

**Response (`AskResponse`):**
```json
{
  "answer": "URGENT REFERRAL ALERT: ...\n\nPregnant woman presents with severe headache... [ANC-2]",
  "urgency": "urgent_referral",
  "red_flags_detected": ["Pregnancy severe preeclampsia/eclampsia warning (...)"],
  "citations": [
    {"section_id": "ANC-2", "title": "Pregnancy Danger Signs Requiring Urgent Referral", "source_file": "maternal_anc.md", "score": 1.0}
  ],
  "model_used": "tenaguide-270m",
  "latency_ms": 418.57,
  "tts_audio_base64": null,
  "tts_mime_type": null
}
```

## `POST /v1/ask/stream`
Server-Sent Events (SSE) stream using the same `AskRequest` body. Configure Nginx with `proxy_buffering off`.

**Events emitted:**
1. `event: metadata` — `{"urgency", "red_flags_detected", "citations"}`
2. `event: token` — `{"text": "..."}`
3. `event: done` — `{}`

## `POST /v1/voice/ask`
Multipart voice query endpoint (`whisper.cpp` / `faster-whisper` ASR → safety → RAG → LLM → optional `edge-tts` MP3).

**Form fields:**
- `audio`: audio file upload (`<= 10 MB`; `400` if empty, `413` if oversized, `422` if speech cannot be transcribed)
- `language`: string (default `"en"`)
- `include_tts`: boolean (default `true`)

**Response (`VoiceAskResponse`):** includes all `AskResponse` fields plus `transcript` and `detected_language`.
