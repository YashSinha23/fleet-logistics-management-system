"""Run five hosted requests using the current terminal's GROQ_API_KEY."""

import os

from benchmark_common import post_json, run_benchmark

GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
MODEL = "openai/gpt-oss-20b"


def calculate_metrics(result):
    usage = result["usage"]
    seconds = usage["completion_time"]
    return {
        "queue_time_s": usage.get("queue_time"),
        "prompt_time_s": round(usage["prompt_time"], 3),
        "generation_time_s": round(seconds, 3),
        "input_tokens": usage["prompt_tokens"],
        "output_tokens": usage["completion_tokens"],
        "reasoning_tokens": (usage.get("completion_tokens_details") or {}).get("reasoning_tokens", 0),
        "total_tokens": usage["total_tokens"],
        "tokens_per_second": round(usage["completion_tokens"] / seconds, 2) if seconds else None,
        "finish_reason": result["choices"][0].get("finish_reason"),
    }


def run_inference(prompt):
    key = os.getenv("GROQ_API_KEY", "").strip()
    if not key:
        raise SystemExit("Set GROQ_API_KEY in this PowerShell session before running.")
    payload = {
        "model": MODEL,
        "messages": [{"role": "user", "content": prompt}],
        "temperature": 0,
        "seed": 42,
        "max_completion_tokens": 512,
    }
    headers = {
        "Authorization": f"Bearer {key}",
        "User-Agent": "FleetFlow-AI-Benchmark/1.0",
    }
    result, latency = post_json(GROQ_URL, payload, timeout=60, headers=headers)
    answer = result["choices"][0]["message"]["content"]
    return answer, latency, calculate_metrics(result)


if __name__ == "__main__":
    run_benchmark(MODEL, run_inference)
