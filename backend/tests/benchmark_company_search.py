"""Read-only company-name search benchmark. Requires mysql on PATH and a populated local schema."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import math
from pathlib import Path
import random
import re
from statistics import median
import subprocess
from time import perf_counter
from urllib.parse import urlencode
from urllib.request import urlopen

TERMS = ("삼성전자", "산업", "전", "벤치마크일치없음Z91")
COLUMNS = "c.company_id, c.name, c.corp_code, c.address, c.industry_code, c.homepage"
PAGE_SIZE = 20
WARMUP = 3


def statements(term):
    # Encode fixed benchmark data without depending on the SQL session's quoting mode.
    literal = "CONVERT(X'" + term.encode("utf-8").hex() + "' USING utf8mb4)"
    predicate = f"LOCATE({literal}, c.name) > 0"
    first_page = f"FROM companies c WHERE {predicate} ORDER BY c.name, c.company_id LIMIT {PAGE_SIZE}"
    baseline = f"SELECT {COLUMNS} {first_page}"
    candidate = (f"SELECT {COLUMNS} FROM (SELECT c.company_id, c.name {first_page}) p "
                 "JOIN companies c ON c.company_id=p.company_id ORDER BY p.name, p.company_id")
    count = f"SELECT COUNT(*) FROM companies c WHERE {predicate}"
    return {"baseline": baseline, "candidate": candidate, "count": count}


def distribution(samples):
    ordered = sorted(samples)
    return {"n": len(samples), "p50_ms": round(median(ordered), 2),
            "p95_ms": round(ordered[math.ceil(0.95 * len(ordered)) - 1], 2)}


def sql_benchmark(args):
    queries = [statements(term) for term in TERMS]
    sql = ["SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ",
           "START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY",
           "SELECT VERSION(),COUNT(*) FROM companies"]
    order = []
    for iteration in range(-WARMUP, args.runs):
        cases = list(range(len(TERMS)))
        random.Random(iteration).shuffle(cases)
        for index in cases:
            plans = ["baseline", "candidate"] if (iteration + index) % 2 == 0 else ["candidate", "baseline"]
            for plan in [*plans, "count"]:
                sql.extend(["SET @bench_start=NOW(6)", queries[index][plan],
                            "SELECT 'BENCH_END', TIMESTAMPDIFF(MICROSECOND,@bench_start,NOW(6))"])
                order.append((iteration, index, plan))
    sql.append("ROLLBACK")
    cmd = ["mysql"]
    if args.defaults_file:
        cmd += [f"--defaults-file={args.defaults_file.resolve()}", "--no-login-paths"]
    cmd += ["--protocol=tcp", "--host=127.0.0.1", f"--port={args.db_port}", f"--database={args.database}",
            "--batch", "--skip-column-names", "--default-character-set=utf8mb4", "--connect-timeout=5"]
    output = subprocess.run(cmd, input=";\n".join(sql) + ";\n", stdout=subprocess.PIPE,
                            check=True, encoding="utf-8").stdout
    lines = iter(output.splitlines())
    version, companies = next(lines).split("\t")
    samples = [{plan: [] for plan in queries[0]} for _ in TERMS]
    expected = [{} for _ in TERMS]
    for iteration, index, plan in order:
        rows = []
        for line in lines:
            if line.startswith("BENCH_END\t"):
                elapsed = int(line.partition("\t")[2]) / 1000
                break
            rows.append(line)
        else:
            raise RuntimeError("Incomplete mysql timing result")
        key = "count" if plan == "count" else "ordered_page"
        if expected[index].setdefault(key, rows) != rows:
            raise RuntimeError(f"Different results for {TERMS[index]} ({plan}, round {iteration})")
        if iteration >= 0:
            samples[index][plan].append(elapsed)
    if list(lines):
        raise RuntimeError("Unexpected mysql output")
    details = {}
    for term, result, timings in zip(TERMS, expected, samples):
        total = int(result["count"][0])
        ids = [int(line.partition("\t")[0]) for line in result["ordered_page"]]
        if len(ids) != min(PAGE_SIZE, total):
            raise RuntimeError(f"Page count mismatch for {term}")
        details[term] = {"total": total, "ordered_ids": ids,
                         "sql": {plan: distribution(times) for plan, times in timings.items()}}
    return {"mysql": version, "companies": int(companies), "warmup_rounds": WARMUP, "terms": details}


def http_benchmark(report, port, runs):
    def get(term):
        query = urlencode({"keyword": term, "page": 0, "size": PAGE_SIZE})
        start = perf_counter()
        with urlopen(f"http://127.0.0.1:{port}/api/v1/companies?{query}", timeout=30) as resp:
            raw = resp.read()
        ms = (perf_counter() - start) * 1000
        actual = json.loads(raw)
        expected = report["terms"][term]
        if (actual["totalElements"] != expected["total"]
                or [row["companyId"] for row in actual["items"]] != expected["ordered_ids"]):
            raise RuntimeError(f"HTTP results differ from the measured database for {term}")
        return term, ms

    for workers in (1, 4):
        times = {term: [] for term in TERMS}
        with ThreadPoolExecutor(max_workers=workers) as pool:
            list(pool.map(get, TERMS * WARMUP))
            corpus = list(TERMS) * runs
            random.Random(42).shuffle(corpus)
            for term, ms in pool.map(get, corpus):
                times[term].append(ms)
        for term in TERMS:
            report["terms"][term][f"http_c{workers}"] = distribution(times[term])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--defaults-file", type=Path, help="MySQL client option file containing [client] credentials")
    parser.add_argument("--db-port", type=int, default=33317)
    parser.add_argument("--database", default="career_dev")
    parser.add_argument("--http-port", type=int, help="Also measure the loopback API connected to the same dataset")
    parser.add_argument("--runs", type=int, default=25, help="Measured repetitions per term and method")
    args = parser.parse_args()
    if not re.fullmatch(r"[a-zA-Z0-9_]+", args.database) or not 20 <= args.runs <= 200:
        parser.error("Supply a local schema name and 20–200 measured repetitions.")
    report = sql_benchmark(args)
    if args.http_port:
        http_benchmark(report, args.http_port, args.runs)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
