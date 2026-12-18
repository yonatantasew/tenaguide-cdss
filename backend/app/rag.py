import math
import re
from dataclasses import dataclass
from pathlib import Path

import httpx

from app.config import settings
from app.schemas import Citation


@dataclass(frozen=True)
class GuidelineChunk:
    section_id: str
    title: str
    source_file: str
    content: str


_TOKEN_RE = re.compile(r"[a-z0-9]{2,}")


def _tokenize(text: str) -> set[str]:
    return set(_TOKEN_RE.findall(text.lower()))


def _cosine(a: list[float], b: list[float]) -> float:
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na == 0.0 or nb == 0.0:
        return 0.0
    return max(0.0, min(1.0, dot / (na * nb)))


class GuidelineIndex:
    """Loads markdown guideline sections and retrieves top-k chunks with citations."""

    def __init__(self, guidelines_dir: Path | None = None) -> None:
        self.guidelines_dir = guidelines_dir or settings.guidelines_dir
        self.chunks: list[GuidelineChunk] = []
        self._embeddings: list[list[float]] | None = None
        self._load_chunks()

    def _load_chunks(self) -> None:
        if not self.guidelines_dir.exists():
            return
        for path in sorted(self.guidelines_dir.glob("*.md")):
            if path.name.startswith("."):
                continue
            text = path.read_text(encoding="utf-8")
            sections = re.split(r"^##\s+", text, flags=re.M)
            for sec in sections[1:]:
                lines = sec.strip().splitlines()
                if not lines:
                    continue
                header = lines[0].strip()
                body = "\n".join(lines[1:]).strip()
                m = re.match(r"^([A-Z]+-\d+):\s*(.+)$", header)
                sec_id = m.group(1) if m else path.stem.upper()
                title = m.group(2) if m else header
                self.chunks.append(
                    GuidelineChunk(
                        section_id=sec_id,
                        title=title,
                        source_file=path.name,
                        content=f"{header}\n{body}",
                    )
                )

    async def _embed_ollama(self, text: str) -> list[float] | None:
        if not settings.use_ollama:
            return None
        try:
            async with httpx.AsyncClient(timeout=4.0) as client:
                r = await client.post(
                    f"{settings.ollama_base_url}/api/embeddings",
                    json={"model": settings.ollama_embed_model, "prompt": text},
                )
                if r.status_code == 200:
                    vec = r.json().get("embedding")
                    if isinstance(vec, list) and vec:
                        return vec
        except Exception:
            return None
        return None

    async def ensure_embeddings(self) -> bool:
        if self._embeddings is not None:
            return True
        if not settings.use_ollama or not self.chunks:
            return False
        vecs: list[list[float]] = []
        for ch in self.chunks:
            v = await self._embed_ollama(ch.content)
            if v is None:
                return False
            vecs.append(v)
        self._embeddings = vecs
        return True

    async def search(self, query: str, top_k: int = 3) -> list[tuple[GuidelineChunk, float]]:
        if not self.chunks:
            return []

        if await self.ensure_embeddings():
            q_vec = await self._embed_ollama(query)
            if q_vec is not None and self._embeddings is not None:
                scored = [
                    (ch, round(_cosine(q_vec, emb), 4))
                    for ch, emb in zip(self.chunks, self._embeddings)
                ]
                scored.sort(key=lambda x: x[1], reverse=True)
                return scored[:top_k]

        # Deterministic lexical fallback (works offline / in CI without Ollama)
        q_tokens = _tokenize(query)
        scored_lex: list[tuple[GuidelineChunk, float]] = []
        for ch in self.chunks:
            c_tokens = _tokenize(ch.content)
            if not q_tokens or not c_tokens:
                score = 0.0
            else:
                overlap = len(q_tokens & c_tokens)
                score = round(min(1.0, overlap / max(1, min(len(q_tokens), 8))), 4)
            scored_lex.append((ch, score))
        scored_lex.sort(key=lambda x: x[1], reverse=True)
        return scored_lex[:top_k]

    @staticmethod
    def to_citations(results: list[tuple[GuidelineChunk, float]]) -> list[Citation]:
        return [
            Citation(
                section_id=ch.section_id,
                title=ch.title,
                source_file=ch.source_file,
                score=score,
            )
            for ch, score in results
        ]
