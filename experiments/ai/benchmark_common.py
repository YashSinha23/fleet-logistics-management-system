"""Shared inputs, HTTP timing and reporting for both provider experiments."""

import json
from statistics import mean
import time
import urllib.error
import urllib.request


QUESTIONS = [
    "What is the base delivery fee?",
    "How much does a 3 mile delivery cost?",
    "How much does a 7.5 mile delivery cost?",
    "Do I pay for the driver's journey to pickup?",
    "What is the refund policy?"
]


KNOWLEDGE = """
Document: Delivery Pricing Policy

FleetFlow charges a base fee of $5.00 USD
and $2.00 per road mile.

Fractional miles are included.

Only the driving distance from pickup to
drop-off is billable.

The driver's journey to pickup is excluded
from the delivery charge.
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


def post_json(url, payload, timeout, headers=None):
    request = urllib.request.Request(
        url,
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json", **(headers or {})},
        method="POST",
    )
    start = time.perf_counter()
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            result = json.load(response)
    except urllib.error.HTTPError as exc:
        hint = {
            401: "Check the API key in this terminal.",
            404: "Check the endpoint and model name.",
            429: "Rate limit reached. Check your quota before retrying.",
        }.get(exc.code, "Check provider availability and request settings.")
        raise SystemExit(f"HTTP {exc.code} from {url}. {hint}") from None
    except (OSError, json.JSONDecodeError) as exc:
        raise SystemExit(f"Request to {url} failed ({type(exc).__name__}). Check connectivity and service status.") from None
    return result, time.perf_counter() - start


def run_benchmark(model, run_inference):
    print(f"Model: {model}")
    latencies = []
    for index, question in enumerate(QUESTIONS, start=1):
        print(f"[{index}/{len(QUESTIONS)}] {question}", flush=True)
        answer, latency, metrics = run_inference(build_prompt(question))
        latencies.append(latency)
        print((answer or "").strip() or "[No visible answer]")
        print(json.dumps({"latency_s": round(latency, 3), **metrics}, indent=2))
        print("-" * 60)

    print(f"First request: {latencies[0]:.3f} s")
    print(f"Mean of remaining requests: {mean(latencies[1:]):.3f} s")
    print(f"Overall mean: {mean(latencies):.3f} s")
