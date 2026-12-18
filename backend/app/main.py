import json
import time
from collections import Counter

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import PlainTextResponse, StreamingResponse

from app.config import settings
from app.llm import generate_answer, stream_answer_tokens
from app.rag import GuidelineIndex
from app.safety import evaluate_query_safety
from app.schemas import AskRequest, AskResponse, UrgencyLevel, VoiceAskResponse
from app.voice import synthesize_speech_base64, transcribe_audio_bytes

app = FastAPI(title=settings.app_name, version="0.1.0")
index = GuidelineIndex()
metrics: Counter[str] = Counter()


@app.get("/health")
async def health() -> dict[str, object]:
    return {
        "status": "ok",
        "guidelines_loaded": len(index.chunks),
        "ollama_enabled": settings.use_ollama,
    }


@app.get("/metrics", response_class=PlainTextResponse)
async def prometheus_metrics() -> str:
    lines = [
        f"cdss_requests_total {metrics['requests_total']}",
        f"cdss_urgent_referrals_total {metrics['urgent_referrals_total']}",
        f"cdss_out_of_scope_total {metrics['out_of_scope_total']}",
        f"cdss_voice_requests_total {metrics['voice_requests_total']}",
    ]
    return "\n".join(lines) + "\n"


@app.get("/v1/guidelines")
async def list_guidelines() -> list[dict[str, str]]:
    return [
        {"section_id": c.section_id, "title": c.title, "source_file": c.source_file}
        for c in index.chunks
    ]


@app.post("/v1/ask", response_model=AskResponse)
async def ask(req: AskRequest) -> AskResponse:
    t0 = time.perf_counter()
    metrics["requests_total"] += 1

    safety = evaluate_query_safety(req.query)
    if safety.urgency == UrgencyLevel.URGENT_REFERRAL:
        metrics["urgent_referrals_total"] += 1
    elif safety.urgency == UrgencyLevel.OUT_OF_SCOPE:
        metrics["out_of_scope_total"] += 1

    results = [] if safety.refusal_message else await index.search(req.query, top_k=req.top_k)
    answer, model_used = await generate_answer(req.query, safety, results, language=req.language)

    tts_b64, tts_mime = (None, None)
    if req.include_tts:
        try:
            tts_b64, tts_mime = await synthesize_speech_base64(answer, language=req.language)
        except Exception:
            tts_b64, tts_mime = (None, None)

    latency_ms = round((time.perf_counter() - t0) * 1000.0, 2)

    return AskResponse(
        answer=answer,
        urgency=safety.urgency,
        red_flags_detected=safety.red_flags,
        citations=index.to_citations(results),
        model_used=model_used,
        latency_ms=latency_ms,
        tts_audio_base64=tts_b64,
        tts_mime_type=tts_mime,
    )


@app.post("/v1/ask/stream")
async def ask_stream(req: AskRequest) -> StreamingResponse:
    metrics["requests_total"] += 1
    safety = evaluate_query_safety(req.query)
    if safety.urgency == UrgencyLevel.URGENT_REFERRAL:
        metrics["urgent_referrals_total"] += 1
    elif safety.urgency == UrgencyLevel.OUT_OF_SCOPE:
        metrics["out_of_scope_total"] += 1

    results = [] if safety.refusal_message else await index.search(req.query, top_k=req.top_k)
    citations = [c.model_dump() for c in index.to_citations(results)]

    async def event_stream():
        meta = {
            "urgency": safety.urgency.value,
            "red_flags_detected": safety.red_flags,
            "citations": citations,
        }
        yield f"event: metadata\ndata: {json.dumps(meta)}\n\n"
        async for tok in stream_answer_tokens(req.query, safety, results, language=req.language):
            yield f"event: token\ndata: {json.dumps({'text': tok})}\n\n"
        yield "event: done\ndata: {}\n\n"

    return StreamingResponse(event_stream(), media_type="text/event-stream")


@app.post("/v1/voice/ask", response_model=VoiceAskResponse)
async def voice_ask(
    audio: UploadFile = File(...),
    language: str = Form("en"),
    include_tts: bool = Form(True),
) -> VoiceAskResponse:
    t0 = time.perf_counter()
    metrics["requests_total"] += 1
    metrics["voice_requests_total"] += 1

    raw = await audio.read()
    if not raw:
        raise HTTPException(status_code=400, detail="Empty audio payload")
    if len(raw) > settings.max_audio_bytes:
        raise HTTPException(status_code=413, detail="Audio exceeds 10 MB limit")

    suffix = "." + (audio.filename.rsplit(".", 1)[-1] if audio.filename and "." in audio.filename else "wav")
    transcript, detected_lang = transcribe_audio_bytes(raw, suffix=suffix)
    if not transcript:
        raise HTTPException(status_code=422, detail="Could not transcribe speech from audio")

    safety = evaluate_query_safety(transcript)
    if safety.urgency == UrgencyLevel.URGENT_REFERRAL:
        metrics["urgent_referrals_total"] += 1
    elif safety.urgency == UrgencyLevel.OUT_OF_SCOPE:
        metrics["out_of_scope_total"] += 1
    results = [] if safety.refusal_message else await index.search(transcript, top_k=3)
    answer, model_used = await generate_answer(transcript, safety, results, language=language)

    tts_b64, tts_mime = (None, None)
    if include_tts:
        try:
            tts_b64, tts_mime = await synthesize_speech_base64(answer, language=language)
        except Exception:
            tts_b64, tts_mime = (None, None)

    latency_ms = round((time.perf_counter() - t0) * 1000.0, 2)
    return VoiceAskResponse(
        transcript=transcript,
        detected_language=detected_lang,
        answer=answer,
        urgency=safety.urgency,
        red_flags_detected=safety.red_flags,
        citations=index.to_citations(results),
        model_used=model_used,
        latency_ms=latency_ms,
        tts_audio_base64=tts_b64,
        tts_mime_type=tts_mime,
    )
