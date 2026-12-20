from pathlib import Path
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="CDSS_", extra="ignore")

    app_name: str = "TenaGuide Clinical Voice CDSS"
    guidelines_dir: Path = Path(__file__).resolve().parent.parent / "data" / "guidelines"
    ollama_base_url: str = "http://localhost:11434"
    ollama_embed_model: str = "nomic-embed-text:latest"
    ollama_chat_model: str = "gemma4:e4b"
    use_ollama: bool = True
    use_llama_server: bool = False
    llama_server_url: str = "http://127.0.0.1:8081"
    llama_server_model: str = "tenaguide-270m"
    whisper_model_size: str = "tiny"
    whisper_cpp_model: Path = Path(__file__).resolve().parent.parent / "models" / "ggml-tiny-q5_1.bin"
    default_tts_voice_en: str = "en-US-JennyNeural"
    default_tts_voice_am: str = "am-ET-MekdesNeural"
    max_audio_bytes: int = 10 * 1024 * 1024  # 10 MB


settings = Settings()
