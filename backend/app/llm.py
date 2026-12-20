import json
from collections.abc import AsyncIterator

import httpx

from app.config import settings
from app.rag import GuidelineChunk
from app.safety import SafetyCheckResult


_LANG_LABELS: dict[str, str] = {
    "am": "Amharic (Ge'ez script)",
    "om": "Afaan Oromoo (Latin Qubee script)",
    "ti": "Tigrigna (Ge'ez script)",
    "so": "Somali",
}

_URGENT_PREFIX_BY_LANG: dict[str, str] = {
    "am": "አስቸኳይ ማስጠንቀቂያ፡ የአደጋ ምልክት ተገኝቷል። ታካሚውን ወዲያውኑ ወደ ጤና ጣቢያ ወይም ሆስፒታል ይላኩ።",
    "om": "AKEEKACHISA HATATTAMAA: Mallattoon balaa argameera. Dhukkubsataa battalumatti gara buufata fayyaa ykn hospitaalaa dhihoo ergaa.",
    "ti": "ህጹጽ መጠንቀቕታ፡ ምልክት ሓደጋ ተረኺቡ ኣሎ። ነቲ ሕሙም ብቕልጡፍ ናብ ቀረባ ማእከል ጥዕና ወይ ሆስፒታል ስደድዎ።",
    "so": "DIGNIIN DEGDEG AH: Calaamad khatar ah ayaa la helay. Bukaan-socodka isla markiiba u gudbi xarunta caafimaadka ama isbitaalka kuugu dhow.",
}


def _build_prompt(query: str, chunks: list[tuple[GuidelineChunk, float]], language: str) -> str:
    context = "\n\n".join(
        f"[{ch.section_id} | {ch.title}]\n{ch.content[:700]}"
        for ch, _ in chunks[:2]
    )
    if language in _LANG_LABELS:
        lang_note = (
            f"Respond ONLY in clear, concise {_LANG_LABELS[language]} in 2-4 sentences, "
            "keeping section IDs like [ANC-2] in brackets."
        )
    else:
        lang_note = "Respond in clear, concise English in 2-4 sentences."
    return (
        "You are a clinical decision-support assistant for Community Health Workers / Health Extension Workers.\n"
        "RULES:\n"
        "1. Answer ONLY using the provided clinical guideline excerpts.\n"
        "2. Always cite section IDs in brackets, e.g. [ANC-2] or [IMCI-2].\n"
        "3. Never invent medication dosages or diagnoses not in the excerpts.\n"
        f"4. {lang_note}\n\n"
        f"GUIDELINE EXCERPTS:\n{context}\n\n"
        f"QUESTION: {query}\n\nANSWER:"
    )


def _extractive_fallback(
    safety: SafetyCheckResult,
    chunks: list[tuple[GuidelineChunk, float]],
) -> str:
    parts: list[str] = []
    if safety.mandatory_prefix:
        parts.append(safety.mandatory_prefix)
    if not chunks:
        parts.append("No matching clinical guideline section found. Consult a supervisor or refer if unsure.")
        return "\n\n".join(parts)
    for ch, _ in chunks[:2]:
        parts.append(f"[{ch.section_id}] {ch.content}")
    return "\n\n".join(parts)


_LLAMA_JSON_SCHEMA = {
    "type": "object",
    "properties": {
        "urgency": {"type": "string", "enum": ["routine", "urgent_referral", "out_of_scope"]},
        "citations": {"type": "array", "items": {"type": "string"}},
        "red_flags": {"type": "array", "items": {"type": "string"}},
        "action_summary": {"type": "string"},
    },
    "required": ["urgency", "citations", "red_flags", "action_summary"],
}

_DISTILL_SYSTEM_PROMPT = (
    "You are TenaGuide, an offline clinical decision-support assistant for community health workers. "
    "Using ONLY the provided guideline context, return valid JSON with exact keys: "
    'urgency ("routine" | "urgent_referral" | "out_of_scope"), '
    "citations (list of section IDs), "
    "red_flags (list of strings), "
    "action_summary (1-2 concise sentences). "
    "Never invent diagnoses or ignore danger signs."
)


async def _call_llama_server(query: str, chunks: list[tuple[GuidelineChunk, float]]) -> str | None:
    context = "\n\n".join(f"[{ch.section_id}] {ch.title}\n{ch.content}" for ch, _ in chunks[:1])
    messages = [
        {"role": "system", "content": _DISTILL_SYSTEM_PROMPT},
        {"role": "user", "content": f"Guideline context:\n{context}\n\nCHW query: {query}"},
    ]
    try:
        async with httpx.AsyncClient(timeout=30.0) as client:
            r = await client.post(
                f"{settings.llama_server_url.rstrip('/')}/v1/chat/completions",
                json={
                    "model": settings.llama_server_model,
                    "messages": messages,
                    "temperature": 0.0,
                    "max_tokens": 256,
                    "response_format": {"type": "json_object", "schema": _LLAMA_JSON_SCHEMA},
                },
            )
            if r.status_code == 200:
                raw = r.json()["choices"][0]["message"]["content"]
                obj = json.loads(raw)
                summary = str(obj.get("action_summary", "")).strip()
                cits = [c for c in (obj.get("citations") or []) if c]
                if summary:
                    cite_tag = f" [{' '.join(cits)}]" if cits else ""
                    return f"{summary}{cite_tag}"
    except Exception:
        return None
    return None


async def generate_answer(
    query: str,
    safety: SafetyCheckResult,
    chunks: list[tuple[GuidelineChunk, float]],
    language: str = "en",
) -> tuple[str, str]:
    """Return (answer_text, model_used)."""
    if safety.refusal_message:
        return safety.refusal_message, "guardrail-refusal"

    if settings.use_llama_server and chunks and language == "en":
        text = await _call_llama_server(query, chunks)
        if text:
            if safety.mandatory_prefix:
                text = f"{safety.mandatory_prefix}\n\n{text}"
            return text, settings.llama_server_model

    if settings.use_ollama and chunks:
        prompt = _build_prompt(query, chunks, language)
        model_name = "gemma4:e4b" if language != "en" else "gemma2:2b"
        try:
            async with httpx.AsyncClient(timeout=90.0) as client:
                r = await client.post(
                    f"{settings.ollama_base_url}/api/generate",
                    json={
                        "model": model_name,
                        "prompt": prompt,
                        "stream": False,
                        "think": False,
                        "options": {"num_predict": 220},
                    },
                )
                if r.status_code == 200:
                    text = (r.json().get("response") or "").strip()
                    if text:
                        if safety.mandatory_prefix:
                            prefix = _URGENT_PREFIX_BY_LANG.get(language, safety.mandatory_prefix)
                            text = f"{prefix}\n\n{text}"
                        return text, model_name
        except Exception:
            pass

    return _extractive_fallback(safety, chunks), "extractive-guideline-fallback"


async def stream_answer_tokens(
    query: str,
    safety: SafetyCheckResult,
    chunks: list[tuple[GuidelineChunk, float]],
    language: str = "en",
) -> AsyncIterator[str]:
    """Yield text chunks for SSE streaming."""
    if safety.refusal_message:
        yield safety.refusal_message
        return

    if safety.mandatory_prefix:
        yield f"{safety.mandatory_prefix}\n\n"

    if settings.use_llama_server and chunks and language == "en":
        text = await _call_llama_server(query, chunks)
        if text:
            for word in text.split(" "):
                yield word + " "
            return

    if settings.use_ollama and chunks:
        prompt = _build_prompt(query, chunks, language)
        model_name = "gemma4:e4b" if language == "am" else "gemma2:2b"
        try:
            async with httpx.AsyncClient(timeout=90.0) as client:
                async with client.stream(
                    "POST",
                    f"{settings.ollama_base_url}/api/generate",
                    json={"model": model_name, "prompt": prompt, "stream": True, "think": False},
                ) as resp:
                    if resp.status_code == 200:
                        emitted = False
                        async for line in resp.aiter_lines():
                            if not line:
                                continue
                            payload = json.loads(line)
                            tok = payload.get("response", "")
                            if tok:
                                emitted = True
                                yield tok
                            if payload.get("done"):
                                break
                        if emitted:
                            return
        except Exception:
            pass

    # Deterministic fallback stream
    fallback = _extractive_fallback(
        SafetyCheckResult(urgency=safety.urgency, red_flags=safety.red_flags),
        chunks,
    )
    for word in fallback.split(" "):
        yield word + " "
