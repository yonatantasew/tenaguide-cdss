"""Fine-tune / SFT-distill Gemma 3 270M Instruct for TenaGuide on low-RAM Android devices.

Run on a free Google Colab T4 GPU or any CUDA/MPS machine:
  pip install -U torch transformers peft trl datasets accelerate bitsandbytes
  python distill/train_gemma_270m.py --data distill/data/train.jsonl --out-dir distill/out/tenaguide-gemma3-270m

Note: google/gemma-3-270m-it is gated on Hugging Face. Run `huggingface-cli login`
after accepting the Gemma license on HF before training.
"""

from __future__ import annotations

import argparse
from pathlib import Path


def parse_args() -> argparse.Namespace:
    p = argparse.ArgumentParser(description="QLoRA SFT distillation for Gemma 3 270M.")
    p.add_argument("--base-model", default="google/gemma-3-270m-it")
    p.add_argument("--data", type=Path, default=Path("distill/data/train.jsonl"))
    p.add_argument("--out-dir", type=Path, default=Path("distill/out/tenaguide-gemma3-270m"))
    p.add_argument("--epochs", type=int, default=4)
    p.add_argument("--batch-size", type=int, default=2)
    p.add_argument("--grad-accum", type=int, default=4)
    p.add_argument("--lr", type=float, default=2e-4)
    p.add_argument("--max-seq-len", type=int, default=512)
    p.add_argument("--lora-r", type=int, default=16)
    p.add_argument("--lora-alpha", type=int, default=32)
    p.add_argument("--merge", action="store_true", help="Merge LoRA adapter into full fp16 weights after training.")
    return p.parse_args()


def main() -> None:
    args = parse_args()

    # Lazy imports so --help works without GPU ML packages installed.
    import torch
    from datasets import load_dataset
    from peft import LoraConfig
    from transformers import AutoModelForCausalLM, AutoTokenizer, BitsAndBytesConfig
    from trl import SFTConfig, SFTTrainer

    use_cuda = torch.cuda.is_available()
    use_bf16 = use_cuda and torch.cuda.get_device_capability(0)[0] >= 8
    # Gemma 3 overflows in fp16 on T4 (sm_75); use fp32 for small models when native bf16 is unavailable.
    use_fp32_fallback = use_cuda and not use_bf16 and "270m" in args.base_model.lower()

    print(f"Base model : {args.base_model}")
    print(f"Dataset    : {args.data}")
    print(f"Device     : {'cuda' if use_cuda else ('mps' if torch.backends.mps.is_available() else 'cpu')} (dtype={'bf16' if use_bf16 else ('fp32' if use_fp32_fallback else 'fp16')})")

    tokenizer = AutoTokenizer.from_pretrained(args.base_model)
    if tokenizer.pad_token is None:
        tokenizer.pad_token = tokenizer.eos_token

    quant_config = None
    if use_cuda and not use_fp32_fallback:
        quant_config = BitsAndBytesConfig(
            load_in_4bit=True,
            bnb_4bit_quant_type="nf4",
            bnb_4bit_compute_dtype=torch.bfloat16 if use_bf16 else torch.float16,
            bnb_4bit_use_double_quant=True,
        )

    model_dtype = torch.bfloat16 if use_bf16 else (torch.float32 if use_fp32_fallback else torch.float16)
    model = AutoModelForCausalLM.from_pretrained(
        args.base_model,
        quantization_config=quant_config,
        device_map="auto" if use_cuda else None,
        dtype=model_dtype,
    )

    dataset = load_dataset("json", data_files=str(args.data), split="train")

    def format_row(example: dict) -> dict:
        text = tokenizer.apply_chat_template(
            example["messages"],
            tokenize=False,
            add_generation_prompt=False,
        )
        return {"text": text}

    dataset = dataset.map(format_row, remove_columns=dataset.column_names)

    peft_config = LoraConfig(
        r=args.lora_r,
        lora_alpha=args.lora_alpha,
        lora_dropout=0.05,
        bias="none",
        task_type="CAUSAL_LM",
        target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
    )

    args.out_dir.mkdir(parents=True, exist_ok=True)
    training_args = SFTConfig(
        output_dir=str(args.out_dir / "adapter"),
        num_train_epochs=args.epochs,
        per_device_train_batch_size=args.batch_size,
        gradient_accumulation_steps=args.grad_accum,
        learning_rate=args.lr,
        lr_scheduler_type="cosine",
        warmup_steps=2,
        logging_steps=5,
        save_strategy="epoch",
        bf16=use_bf16,
        fp16=use_cuda and not use_bf16 and not use_fp32_fallback,
        max_length=args.max_seq_len,
        dataset_text_field="text",
        report_to="none",
    )

    trainer = SFTTrainer(
        model=model,
        args=training_args,
        train_dataset=dataset,
        peft_config=peft_config,
        processing_class=tokenizer,
    )
    trainer.train()

    adapter_dir = args.out_dir / "adapter"
    trainer.model.save_pretrained(str(adapter_dir))
    tokenizer.save_pretrained(str(adapter_dir))
    print(f"Saved LoRA adapter to {adapter_dir}")

    if args.merge:
        from peft import PeftModel

        print("Merging LoRA adapter into base weights...")
        base = AutoModelForCausalLM.from_pretrained(args.base_model, dtype=torch.float16)
        merged = PeftModel.from_pretrained(base, str(adapter_dir)).merge_and_unload()
        merged_dir = args.out_dir / "merged-fp16"
        merged.save_pretrained(str(merged_dir), safe_serialization=True)
        tokenizer.save_pretrained(str(merged_dir))
        print(f"Saved merged model to {merged_dir}")
        print("\nNext — quantize for low-RAM Android (Q4_K_M ~180-250 MB):")
        print(f"  python /path/to/llama.cpp/convert_hf_to_gguf.py {merged_dir} --outfile {args.out_dir}/tenaguide-270m-f16.gguf")
        print(f"  /path/to/llama.cpp/build/bin/llama-quantize {args.out_dir}/tenaguide-270m-f16.gguf {args.out_dir}/tenaguide-270m-q4_k_m.gguf Q4_K_M")


if __name__ == "__main__":
    main()
