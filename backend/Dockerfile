FROM ghcr.io/astral-sh/uv:0.5.11 AS uv
FROM python:3.12-slim-bookworm

RUN --mount=from=uv,source=/uv,target=/bin/uv \
    uv venv /opt/venv
ENV VIRTUAL_ENV=/opt/venv
ENV PATH="/opt/venv/bin:$PATH"

WORKDIR /app
COPY pyproject.toml ./
COPY app ./app
COPY data ./data

RUN --mount=from=uv,source=/uv,target=/bin/uv \
    uv pip install --no-cache fastapi "uvicorn[standard]" pydantic pydantic-settings httpx edge-tts python-multipart

EXPOSE 8090
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8090/health')" || exit 1

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8090"]
