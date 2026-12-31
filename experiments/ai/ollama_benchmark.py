import json
import urllib.request

QUESTIONS = [
    "What is the base delivery fee?",
    "How much does a 3 mile delivery cost?",
    "How much does a 7.5 mile delivery cost?",
    "Do I pay for the driver's journey to pickup?",
    "What is the refund policy?"
]

OLLAMA_URL = "http://localhost:11434/api/generate"

KNOWLEDGE = """Document: Delivery Pricing Policy

FleetFlow charges a base fee of $5.00 USD and $2.00 per road mile.
Fractional miles are included.
Only the driving distance from pickup to drop-off is billable.
The driver's journey to pickup is excluded from the delivery charge.
"""


def build_prompt(question):
    return f"""
You are FleetFlow's customer support assistant.

Answer using only the supplied knowledge.

If the information is insufficient, say so.
Do not invent policies or charges.
Keep the answer under 60 words.
Cite the document title.

KNOWLEDGE:
{KNOWLEDGE}

QUESTION:
{question}
"""


def ns_to_seconds(nanoseconds):
    return nanoseconds / 1_000_000_000


def run_inference(prompt):
    payload = {
        "model": "llama3.2:3b",
        "prompt": prompt,
        "stream": False,
        "options": {
            "temperature": 0,
            "seed": 42,
            "num_ctx": 4096,
            "num_predict": 150
        }
    }
    request = urllib.request.Request(
        OLLAMA_URL,
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST"
    )
    with urllib.request.urlopen(request, timeout=120) as response:
        result = json.load(response)
    return result


def calculate_metrics(result):
    total_time = ns_to_seconds(result["total_duration"])
    load_time = ns_to_seconds(result["load_duration"])
    prompt_time = ns_to_seconds(
        result["prompt_eval_duration"]
    )
    generation_time = ns_to_seconds(
        result["eval_duration"]
    )
    tokens_per_second = (
        result["eval_count"] / generation_time
        if generation_time > 0 else 0
    )
    return {
        "total_time_s": round(total_time, 3),
        "load_time_s": round(load_time, 3),
        "prompt_time_s": round(prompt_time, 3),
        "generation_time_s": round(generation_time, 3),
        "input_tokens": result["prompt_eval_count"],
        "cached_tokens": result.get(
            "prompt_eval_cached_count", 0
        ),
        "output_tokens": result["eval_count"],
        "tokens_per_second": round(tokens_per_second, 2)
    }


if __name__ == "__main__":
    for index, question in enumerate(QUESTIONS, start=1):
        print(f"[{index}/{len(QUESTIONS)}] {question}", flush=True)
        prompt = build_prompt(question)
        result = run_inference(prompt)
        metrics = calculate_metrics(result)
        print(result["response"].strip())
        print(json.dumps(metrics, indent=2))
        print("-" * 60)
