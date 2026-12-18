import base64
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

import edge_tts

from app.config import settings

_whisper_model = None


def _get_whisper_model():
    global _whisper_model
    if _whisper_model is None:
        from faster_whisper import WhisperModel

        _whisper_model = WhisperModel(settings.whisper_model_size, device="cpu", compute_type="int8")
    return _whisper_model


def _transcribe_with_whisper_cli(audio_bytes: bytes, suffix: str) -> tuple[str, str]:
    whisper_bin = shutil.which("whisper-cli")
    ffmpeg_bin = shutil.which("ffmpeg")
    if not whisper_bin or not ffmpeg_bin:
        raise RuntimeError("whisper-cli or ffmpeg not found on PATH")

    with tempfile.TemporaryDirectory() as tmpdir:
        in_path = Path(tmpdir) / f"input{suffix}"
        wav_path = Path(tmpdir) / "audio_16k.wav"
        in_path.write_bytes(audio_bytes)

        subprocess.run(
            [ffmpeg_bin, "-y", "-i", str(in_path), "-ar", "16000", "-ac", "1", "-c:a", "pcm_s16le", str(wav_path)],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        proc = subprocess.run(
            [whisper_bin, "-m", str(settings.whisper_cpp_model), "-f", str(wav_path), "-nt", "-np"],
            check=True,
            capture_output=True,
            text=True,
        )
        transcript = " ".join(line.strip() for line in proc.stdout.splitlines() if line.strip()).strip()
        return transcript, "en"


def transcribe_audio_bytes(audio_bytes: bytes, suffix: str = ".wav") -> tuple[str, str]:
    """Transcribe audio bytes using whisper.cpp (preferred) or faster-whisper."""
    if shutil.which("whisper-cli") and settings.whisper_cpp_model.exists():
        return _transcribe_with_whisper_cli(audio_bytes, suffix)

    with tempfile.NamedTemporaryFile(suffix=suffix, delete=True) as tmp:
        tmp.write(audio_bytes)
        tmp.flush()
        model = _get_whisper_model()
        segments, info = model.transcribe(tmp.name, beam_size=1)
        transcript = " ".join(seg.text.strip() for seg in segments).strip()
        lang = getattr(info, "language", "en") or "en"
        return transcript, lang


def _clean_for_tts(text: str) -> str:
    """Strip markdown symbols and bracketed citation tags so TTS reads naturally."""
    cleaned = re.sub(r"\[[A-Z]+-\d+\]", "", text)
    cleaned = re.sub(r"[*_`#>-]+", " ", cleaned)
    cleaned = re.sub(r"\s+", " ", cleaned).strip()
    return cleaned[:1500]


async def synthesize_speech_base64(text: str, language: str = "en") -> tuple[str, str]:
    """Synthesize text to MP3 via edge-tts and return (base64_audio, mime_type)."""
    voice = settings.default_tts_voice_am if language == "am" else settings.default_tts_voice_en
    spoken = _clean_for_tts(text)
    communicate = edge_tts.Communicate(spoken, voice=voice)
    chunks: list[bytes] = []
    async for msg in communicate.stream():
        if msg["type"] == "audio":
            chunks.append(msg["data"])
    raw = b"".join(chunks)
    return base64.b64encode(raw).decode("ascii"), "audio/mpeg"
