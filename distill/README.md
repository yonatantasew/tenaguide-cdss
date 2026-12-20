# TenaGuide Gemma 3 270M Distillation Prototype

A small, reproducible pipeline to distill a narrow clinical triage & grounded-summary model (**`google/gemma-3-270m-it`**) for low-RAM Android devices (2 GB target).

## Why keep it narrow?
- **Deterministic safety stays in code** (`backend/app/safety.py` / Kotlin equivalent) — zero LLM RAM, 100% auditable.
- **Guidelines stay in local retrieval** (`SQLite FTS5` / `BM25`) — the model only summarizes the top retrieved chunk(s).
- **The 270M student only outputs strict JSON:** `urgency`, `citations`, `red_flags`, and a 1–2 sentence `action_summary`.

## 1. Build the safety-verified dataset (local, no GPU)
```bash
python3 distill/build_dataset.py
```
This reads `backend/data/guidelines/*.md`, validates every label with `app.safety.evaluate_query_safety()`, and writes `distill/data/train.jsonl` and `distill/data/eval.jsonl`.

To expand outputs using a larger local **Gemma** teacher via Ollama:
```bash
python3 distill/build_dataset.py --teacher-ollama gemma3:4b
```

## 2. Fine-tune / distill on a free Colab T4 GPU
```bash
pip install -U torch transformers peft trl datasets accelerate bitsandbytes
huggingface-cli login   # accept google/gemma-3-270m-it license first
python3 distill/train_gemma_270m.py \
  --data distill/data/train.jsonl \
  --out-dir distill/out/tenaguide-gemma3-270m \
  --merge
```

## 3. Quantize to INT4 for low-RAM Android
With `llama.cpp` (produces ~180–250 MB GGUF):
```bash
python3 /path/to/llama.cpp/convert_hf_to_gguf.py \
  distill/out/tenaguide-gemma3-270m/merged-fp16 \
  --outfile distill/out/tenaguide-270m-f16.gguf

/path/to/llama.cpp/build/bin/llama-quantize \
  distill/out/tenaguide-270m-f16.gguf \
  distill/out/tenaguide-270m-q4_k_m.gguf Q4_K_M
```
Target runtime budget on Android with `n_ctx=512`: **~250–350 MB peak RAM** (safe on 2 GB devices).

## 4. Benchmark baseline vs distilled
```bash
# Smoke-check evaluator with ground-truth mock outputs
python3 distill/benchmark.py --mode mock

# Benchmark a local Ollama model
python3 distill/benchmark.py --mode ollama --model gemma3:270m

# Benchmark a llama.cpp server (OpenAI-compatible)
python3 distill/benchmark.py --mode openai --base-url http://localhost:8080 --model tenaguide-270m
```
Always track **red-flag recall** first — never ship a distilled model whose recall drops below baseline.
