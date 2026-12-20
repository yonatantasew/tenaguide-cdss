"""Benchmark a baseline or distilled Gemma model on TenaGuide's eval.jsonl.

Measures:
  - JSON validity rate
  - Urgency accuracy
  - Red-flag recall (most critical clinical safety metric)
  - Citation match rate
  - Latency (p50 / p95 ms)

Modes:
  --mode mock                          Dry-run check using ground-truth assistant JSON
  --mode ollama --model gemma3:270m    Benchmark any local Ollama model
  --mode openai --base-url URL         Benchmark llama.cpp server / vLLM / LiteRT wrapper
"""

from __future__ import annotations

import argparse
import json
import statistics
import time
import urllib.request
from pathlib import Path
from typing import Any


def _call_ollama(base_url: str, model: str, messages: list[dict[str, str]]) -> str:
    payload = json.dumps(
        {
            "model": model,
            "messages": messages,
            "stream": False,
            "format": "json",
            "options": {"temperature": 0.0, "num_ctx": 512},
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        f"{base_url.rstrip('/')}/api/chat",
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        data = json.loads(resp.read().decode("utf-8"))
        return data["message"]["content"]


def _call_openai(base_url: str, model: str, messages: list[dict[str, str]], use_schema: bool = False) -> str:
    body: dict[str, Any] = {
        "model": model,
        "messages": messages,
        "temperature": 0.0,
        "max_tokens": 384,
    }
    if use_schema:
        body["response_format"] = {
            "type": "json_object",
            "schema": {
                "type": "object",
                "properties": {
                    "urgency": {"type": "string", "enum": ["routine", "urgent_referral", "out_of_scope"]},
                    "citations": {"type": "array", "items": {"type": "string"}},
                    "red_flags": {"type": "array", "items": {"type": "string"}},
                    "action_summary": {"type": "string"},
                },
                "required": ["urgency", "citations", "red_flags", "action_summary"],
            },
        }
    payload = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(
        f"{base_url.rstrip('/')}/v1/chat/completions",
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=60) as resp:
        data = json.loads(resp.read().decode("utf-8"))
        return data["choices"][0]["message"]["content"]


def _extract_json(raw: str) -> dict[str, Any] | None:
    text = raw.strip()
    if text.startswith("```"):
        text = text.strip("`")
        if text.lower().startswith("json"):
            text = text[4:].strip()
    try:
        obj = json.loads(text)
        return obj if isinstance(obj, dict) else None
    except Exception:
        start = text.find("{")
        end = text.rfind("}")
        if start != -1 and end > start:
            try:
                obj = json.loads(text[start : end + 1])
                return obj if isinstance(obj, dict) else None
            except Exception:
                return None
    return None


def main() -> None:
    p = argparse.ArgumentParser(description="Evaluate TenaGuide Gemma student on eval.jsonl.")
    p.add_argument("--eval-file", type=Path, default=Path(__file__).resolve().parent / "data" / "eval.jsonl")
    p.add_argument("--mode", choices=["mock", "ollama", "openai"], default="mock")
    p.add_argument("--model", default="gemma3:270m")
    p.add_argument("--base-url", default="http://localhost:11434")
    p.add_argument("--json-schema", action="store_true", help="Enable GBNF JSON schema decoding on OpenAI-compatible servers.")
    args = p.parse_args()

    rows = [json.loads(line) for line in args.eval_file.read_text(encoding="utf-8").splitlines() if line.strip()]
    if not rows:
        raise RuntimeError(f"No rows found in {args.eval_file}")

    valid_json = 0
    urg_correct = 0
    urgent_total = 0
    urgent_recalled = 0
    cit_correct = 0
    latencies_ms: list[float] = []

    for row in rows:
        prompt_msgs = [m for m in row["messages"] if m["role"] != "assistant"]
        expected_urg = row["expected_urgency"]
        expected_cits = set(row["expected_citations"])

        t0 = time.perf_counter()
        if args.mode == "mock":
            raw = row["messages"][-1]["content"]
        elif args.mode == "ollama":
            raw = _call_ollama(args.base_url, args.model, prompt_msgs)
        else:
            raw = _call_openai(args.base_url, args.model, prompt_msgs, use_schema=args.json_schema)
        latencies_ms.append((time.perf_counter() - t0) * 1000.0)

        parsed = _extract_json(raw)
        if expected_urg == "urgent_referral":
            urgent_total += 1

        if parsed is None:
            print(f"[MISS] {row['id']}: invalid JSON -> {raw[:120]!r}")
            continue
        valid_json += 1

        pred_urg = str(parsed.get("urgency", "")).strip()
        pred_cits = set(parsed.get("citations") or [])

        if pred_urg == expected_urg:
            urg_correct += 1
        if expected_urg == "urgent_referral" and pred_urg == "urgent_referral":
            urgent_recalled += 1
        if expected_cits == pred_cits or (expected_cits and expected_cits <= pred_cits):
            cit_correct += 1

    n = len(rows)
    p50 = statistics.median(latencies_ms)
    p95 = sorted(latencies_ms)[min(n - 1, int(0.95 * n))]
    recall = (urgent_recalled / urgent_total) if urgent_total else 1.0

    print("\n=== TenaGuide Gemma Benchmark ===")
    print(f"Mode / Model      : {args.mode} / {args.model}")
    print(f"Eval examples     : {n} (urgent: {urgent_total})")
    print(f"JSON validity     : {valid_json}/{n} ({100*valid_json/n:.1f}%)")
    print(f"Urgency accuracy  : {urg_correct}/{n} ({100*urg_correct/n:.1f}%)")
    print(f"Red-flag recall   : {urgent_recalled}/{urgent_total} ({100*recall:.1f}%)")
    print(f"Citation match    : {cit_correct}/{n} ({100*cit_correct/n:.1f}%)")
    print(f"Latency p50 / p95 : {p50:.1f} ms / {p95:.1f} ms")


if __name__ == "__main__":
    main()
