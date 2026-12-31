"""Run five FleetFlow questions against the local Ollama service."""

from benchmark_common import post_json, run_benchmark

OLLAMA_URL = "http://localhost:11434/api/generate"
MODEL = "llama3.2:3b"


def ns_to_seconds(nanoseconds):
    return nanoseconds / 1_000_000_000


def calculate_metrics(result):
    seconds = ns_to_seconds(result["eval_duration"])
    return {
        "total_time_s": round(ns_to_seconds(result["total_duration"]), 3),
        "load_time_s": round(ns_to_seconds(result["load_duration"]), 3),
        "prompt_time_s": round(ns_to_seconds(result["prompt_eval_duration"]), 3),
        "generation_time_s": round(seconds, 3),
        "input_tokens": result["prompt_eval_count"],
        "cached_tokens": result.get("prompt_eval_cached_count", 0),
        "output_tokens": result["eval_count"],
        "tokens_per_second": round(result["eval_count"] / seconds, 2) if seconds else None,
        "finish_reason": result.get("done_reason"),
    }


def run_inference(prompt):
    payload = {
        "model": MODEL,
        "prompt": prompt,
        "stream": False,
        "options": {"temperature": 0, "seed": 42, "num_ctx": 4096, "num_predict": 150},
    }
    result, latency = post_json(OLLAMA_URL, payload, timeout=120)
    return result["response"], latency, calculate_metrics(result)


if __name__ == "__main__":
    run_benchmark(MODEL, run_inference)
