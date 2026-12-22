"""Compare two running Spring company-search APIs on the same local dataset."""
import argparse
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import hashlib
from http.client import HTTPConnection, HTTPException
import json
import math
from pathlib import Path
import random
from statistics import median
from time import perf_counter_ns
from urllib.parse import urlencode

from benchmark_company_search import PAGE_SIZE, TERMS


CASES = {
    "samsung": {"keyword": TERMS[0]},
    "industry": {"keyword": TERMS[1]},
    "common": {"keyword": TERMS[2]},
    "no_match": {"keyword": TERMS[3]},
    "industry_next": {"keyword": TERMS[1], "page": 1},
    "common_deep": {"keyword": TERMS[2], "page": 200},
    "samsung_disclosure": {"keyword": TERMS[0], "infoType": "DISCLOSURE"},
    "browse_all": {"keyword": ""},
}
PARAMS = {case: {"page": 0, "size": PAGE_SIZE, **query} for case, query in CASES.items()}
BLOCK_SIZE = 5
WARMUPS = 4
SEED = 20261214


def fetch(port, case):
    params = PARAMS[case]
    path = "/api/v1/companies?" + urlencode(params)
    connection = HTTPConnection("127.0.0.1", port, timeout=10)
    try:
        start = perf_counter_ns()
        connection.request("GET", path, headers={"Accept": "application/json", "Connection": "close"})
        response = connection.getresponse()
        body = response.read()
        elapsed = (perf_counter_ns() - start) / 1_000_000
        status = response.status
        if status != 200:
            return case, f"http_{status}", None, None
        data = json.loads(body)
        total, items = data["totalElements"], data["items"]
        page, size = params["page"], params["size"]
        if (data["page"] != page or data["size"] != size or total < 0
                or len(items) != min(size, max(0, total - page * size))
                or len({item["companyId"] for item in items}) != len(items)):
            return case, "invalid_page", None, None
        # Sorting object keys strips formatting differences and preserves all array order and values.
        canonical = json.dumps(data, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode()
        identity = {"sha256": hashlib.sha256(canonical).hexdigest(), "total": total, "returned": len(items)}
        return case, "ok", identity, round(elapsed, 4)
    except TimeoutError:
        return case, "timeout", None, None
    except (OSError, HTTPException) as error:
        return case, type(error).__name__, None, None
    except (ValueError, TypeError, KeyError):
        return case, "invalid_json_or_contract", None, None
    finally:
        connection.close()


def summary(samples):
    if not samples:
        return {"n": 0, "p50_ms": None, "p95_ms": None}
    ordered = sorted(samples)
    return {"n": len(samples), "p50_ms": round(median(ordered), 2),
            "p95_ms": round(ordered[math.ceil(.95 * len(ordered)) - 1], 2)}


def benchmark(ports, runs, seed):
    started = datetime.now(timezone.utc)
    identities = {}
    issues = Counter()
    counts = defaultdict(Counter)
    measured = defaultdict(list)
    blocks = []
    for round_index in range(-1, runs // BLOCK_SIZE):
        warmup = round_index == -1
        workload = list(CASES) * (WARMUPS if warmup else BLOCK_SIZE)
        random.Random(seed + round_index).shuffle(workload)
        for workers in ((1, 4) if round_index % 2 == 0 else (4, 1)):
            variants = ("baseline", "candidate")
            if (seed + round_index + (workers == 4)) % 2:
                variants = tuple(reversed(variants))
            if not warmup:
                blocks.append({"round": round_index + 1, "concurrency": workers, "order": list(variants)})
            for variant in variants:
                # Only one server receives measured traffic at a time. Submit the exact same mixed
                # workload to both variants and keep the per-case sample order in the result.
                with ThreadPoolExecutor(max_workers=workers) as pool:
                    responses = pool.map(lambda case: fetch(ports[variant], case), workload)
                    for case, outcome, identity, elapsed in responses:
                        if outcome == "ok" and identities.setdefault(case, identity) != identity:
                            outcome = "different_response"
                        phase = "warmup" if warmup else "measured"
                        counts[(phase, workers, variant)][outcome] += 1
                        if outcome != "ok":
                            issues[(phase, workers, variant, case, outcome)] += 1
                        if not warmup and outcome == "ok":
                            measured[(workers, variant, case)].append(elapsed)
        if warmup and any(set(outcomes) != {"ok"} for outcomes in counts.values()):
            break
        if not warmup:
            print(f"Completed paired block {round_index + 1}/{runs // BLOCK_SIZE}", flush=True)
    result = {
        "started_at_utc": started.isoformat(timespec="seconds"),
        "finished_at_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "method": {"path": "/api/v1/companies", "transport": "loopback HTTP, new connection per request",
                   "timeout_seconds": 10, "retries": 0, "runs_per_case": runs, "block_size_per_case": BLOCK_SIZE,
                   "warmups_per_case_per_variant_and_concurrency": WARMUPS, "seed": seed,
                   "p95": "nearest rank", "equivalence": "SHA-256 of complete decoded JSON with sorted object keys"},
        "valid": all(set(outcomes) == {"ok"} for outcomes in counts.values()),
        "outcomes": [{"phase": phase, "concurrency": workers, "variant": variant, **outcomes}
                     for (phase, workers, variant), outcomes in counts.items()],
        "issues": [{"phase": phase, "concurrency": workers, "variant": variant, "case": case,
                    "outcome": outcome, "count": n} for (phase, workers, variant, case, outcome), n in issues.items()],
        "block_order": blocks, "cases": {},
    }
    for case, params in PARAMS.items():
        entry = {"params": params, "response": identities.get(case), "concurrency": {}}
        for workers in (1, 4):
            timings = {variant: measured[(workers, variant, case)] for variant in ports}
            stats = {variant: {**summary(samples), "samples_ms": samples} for variant, samples in timings.items()}
            old, new = stats["baseline"]["p95_ms"], stats["candidate"]["p95_ms"]
            if new is not None and old:
                stats["p95_change_percent"] = round((new / old - 1) * 100, 2)
            if len(timings["baseline"]) == len(timings["candidate"]) == runs:
                stats["candidate_faster_median_blocks"] = sum(
                    median(timings["candidate"][i:i + BLOCK_SIZE]) < median(timings["baseline"][i:i + BLOCK_SIZE])
                    for i in range(0, runs, BLOCK_SIZE))
            entry["concurrency"][str(workers)] = stats
        result["cases"][case] = entry
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-port", required=True, type=int)
    parser.add_argument("--candidate-port", required=True, type=int)
    parser.add_argument("--runs", type=int, default=40, help="Measured requests per case, concurrency and variant")
    parser.add_argument("--seed", type=int, default=SEED,
                        help="Corpus shuffle seed; switching between even and odd also reverses variant order")
    parser.add_argument("--output", required=True, type=Path, help="JSON output, including raw elapsed milliseconds")
    args = parser.parse_args()
    if (not all(0 < port <= 65535 for port in (args.baseline_port, args.candidate_port))
            or args.baseline_port == args.candidate_port):
        parser.error("Two different local ports between 1 and 65535 are required.")
    if not 20 <= args.runs <= 200 or args.runs % (2 * BLOCK_SIZE):
        parser.error("Use a multiple of 10 between 20 and 200 so both variants get equal turns starting first.")
    result = benchmark({"baseline": args.baseline_port, "candidate": args.candidate_port}, args.runs, args.seed)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if not result["valid"]:
        raise SystemExit("Incomplete HTTP requests or different responses; inspect the saved outcomes.")


if __name__ == "__main__":
    main()
