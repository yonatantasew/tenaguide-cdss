from enum import Enum
from pydantic import BaseModel, Field


class UrgencyLevel(str, Enum):
    ROUTINE = "routine"
    URGENT_REFERRAL = "urgent_referral"
    OUT_OF_SCOPE = "out_of_scope"


class Citation(BaseModel):
    section_id: str
    title: str
    source_file: str
    score: float = Field(ge=0.0, le=1.0)


class AskRequest(BaseModel):
    query: str = Field(min_length=3, max_length=2000)
    language: str = Field(default="en", pattern="^(en|am|om|ti|so)$")
    top_k: int = Field(default=3, ge=1, le=5)
    include_tts: bool = False


class AskResponse(BaseModel):
    answer: str
    urgency: UrgencyLevel
    red_flags_detected: list[str] = Field(default_factory=list)
    citations: list[Citation] = Field(default_factory=list)
    model_used: str
    latency_ms: float
    tts_audio_base64: str | None = None
    tts_mime_type: str | None = None


class VoiceAskResponse(AskResponse):
    transcript: str
    detected_language: str
    tts_audio_base64: str | None = None
    tts_mime_type: str | None = None
