"""Measure page-number and cursor navigation using the same local Spring Boot JAR and MySQL."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import hashlib
from http.client import HTTPConnection
import json
import os
from pathlib import Path
import random
import re
import shutil
import subprocess
import tempfile
from time import perf_counter
from urllib.parse import urlencode

from benchmark_company_search import distribution
from performance.run_search_servers import BACKEND, app_environment, sha256_file, start_server

# Indexes are zero-based. Search conditions and page sizes are identical across routes.
CASES = {
    "samsung_first": ({"keyword": "삼성전자", "size": 20}, 0),
    "samsung_next": ({"keyword": "삼성전자", "size": 2}, 1),
    "common_first": ({"keyword": "전", "size": 20}, 0),
    "common_next": ({"keyword": "전", "size": 20}, 1),
    "common_deep": ({"keyword": "전", "size": 20}, 200),
    "samsung_disclosure": ({"keyword": "삼성전자", "size": 20, "infoType": "DISCLOSURE"}, 0),
    "no_match": ({"keyword": "벤치마크일치없음Z91", "size": 20}, 0),
}


def query(port, mode, params):
    path = "/api/v1/companies" + ("/scroll" if mode == "scroll" else "")
    target = path + "?" + urlencode(params)
    conn = HTTPConnection("127.0.0.1", port, timeout=10)
    try:
        started = perf_counter()
        conn.request("GET", target, headers={"Accept": "application/json", "Connection": "close"})
        response = conn.getresponse()
        body = response.read()
        elapsed = (perf_counter() - started) * 1000
        if response.status != 200:
            raise RuntimeError(f"{mode} returned HTTP {response.status}")
        return json.loads(body), round(elapsed, 4)
    finally:
        conn.close()


def prepare(port):
    # Reach each continuation exactly as a client would. Never fabricate a boundary from SQL.
    targets, expected, navigation = {}, {}, {}
    for name, (filters, page) in CASES.items():
        legacy = {**filters, "page": page}
        before, _ = query(port, "legacy", legacy)
        token = None
        seen = set()
        chain_times = []
        start = perf_counter()
        for _ in range(page):
            params = {**filters, **({"cursor": token} if token else {})}
            result, duration = query(port, "scroll", params)
            token = result.get("nextCursor")
            ids = [row["companyId"] for row in result["items"]]
            if not result["hasNext"] or not token or len(ids) != filters["size"] or seen.intersection(ids) or len(set(ids)) != len(ids):
                raise RuntimeError(f"Missing or repeating boundary in {name}'s cursor chain")
            seen.update(ids)
            chain_times.append(duration)
        nav_elapsed = (perf_counter() - start) * 1000
        scroll = {**filters, **({"cursor": token} if token else {})}
        after, last_time = query(port, "scroll", scroll)
        has_next = (page + 1) * filters["size"] < before["totalElements"]
        if (before["items"] != after["items"] or after["hasNext"] != has_next
                or bool(after.get("nextCursor")) != has_next or before["page"] != page
                or before["size"] != filters["size"] or seen.intersection(r["companyId"] for r in after["items"])):
            raise RuntimeError(f"Different page contents or continuation in {name}")
        targets[name] = {"legacy": legacy, "scroll": scroll}
        expected[name] = (before, has_next)
        navigation[name] = {"requests_before_target": page, "unique_rows_before_target": len(seen),
                            "chain_wall_ms": round(nav_elapsed, 2) if page else 0,
                            "chain_response_ms": chain_times, "target_scroll_http_ms": last_time}
    return targets, expected, navigation


def capture_scroll_sql(java, jar, env, directory, locations):
    logger = "logging.level.com.ssafy.enterprise.company.CompanyMapper.scroll"
    debug = {**env, "SPRING_APPLICATION_JSON": json.dumps({logger: "DEBUG"})}
    with start_server(java, jar, debug, directory, "scroll", locations, True) as (port, log):
        statements = {}
        for key, filters in (("keyword", {"keyword": "삼성전자"}),
                             ("filtered", {"keyword": "삼성전자", "infoType": "DISCLOSURE"})):
            previous_size = log.stat().st_size
            query(port, "scroll", {**filters, "size": 20})
            with log.open("rb") as stream:
                stream.seek(previous_size)
                text = stream.read().decode("utf-8", errors="replace")
            sql = re.findall(r"Preparing: (SELECT [^\n]+)", text)
            if len(sql) != 1:
                raise RuntimeError("Could not identify the executed scroll SQL in the MyBatis log")
            statements[key] = " ".join(sql[0].split())
        return statements


def measure(port, runs, seed):
    started = datetime.now(timezone.utc).isoformat(timespec="seconds")
    targets, expected, navigation = prepare(port)
    timings = {case: {str(workers): {kind: [] for kind in ("legacy", "scroll")} for workers in (1, 4)} for case in CASES}
    for block in range(-1, runs // 5):
        names = list(CASES) * (3 if block == -1 else 5)
        random.Random(seed + block).shuffle(names)
        for workers in ((1, 4) if block % 2 == 0 else (4, 1)):
            order = ("legacy", "scroll") if (seed + block + int(workers == 4)) % 2 == 0 else ("scroll", "legacy")
            for mode in order:
                with ThreadPoolExecutor(max_workers=workers) as pool:
                    def run(name):
                        doc, ms = query(port, mode, targets[name][mode])
                        old, has_next = expected[name]
                        if mode == "legacy":
                            matches = doc == old
                        else:
                            matches = (doc["items"] == old["items"] and doc["hasNext"] == has_next
                                       and bool(doc.get("nextCursor")) == has_next)
                        if not matches:
                            raise RuntimeError(f"{name}: unstable results or unexpected continuation in {mode}")
                        return name, ms
                    for name, ms in pool.map(run, names):
                        if block >= 0:
                            timings[name][str(workers)][mode].append(ms)
    report = {}
    for case, (filters, page) in CASES.items():
        old, has_next = expected[case]
        canonical = json.dumps(old["items"], ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()
        report[case] = {"query": filters, "page_zero_based": page, "total_matched": old["totalElements"],
                        "returned": len(old["items"]), "has_next": has_next, "items_sha256": hashlib.sha256(canonical).hexdigest(),
                        "cursor_acquisition": navigation[case], "concurrency": {}}
        for workers, pair in timings[case].items():
            report[case]["concurrency"][workers] = {mode: {**distribution(times), "samples_ms": times} for mode, times in pair.items()}
    return {"started_at_utc": started, "finished_at_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
            "runs_per_condition": runs, "warmups_per_condition": 3, "rng_seed": seed, "paired_block_size": 5,
            "workers": [1, 4], "timeout_seconds": 10, "retries": 0, "measured_http_200": runs*len(CASES)*4,
            "warmup_http_200": 3*len(CASES)*4, "all_items_and_order_equal": True, "cases": report}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app-env", type=Path, help="Local file with DB_URL, DB_USER and DB_PASSWORD")
    java = "java.exe" if os.name == "nt" else "java"
    parser.add_argument("--java", default=Path(os.environ["JAVA_HOME"])/"bin"/java if os.environ.get("JAVA_HOME") else shutil.which(java))
    parser.add_argument("--runs", type=int, default=40)
    parser.add_argument("--seed", type=int, default=20261214)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.runs < 20 or args.runs > 200 or args.runs % 10:
        parser.error("--runs must be a multiple of 10 between 20 and 200")
    jars = [p for p in (BACKEND / "build/libs").glob("*.jar") if not p.name.endswith("-plain.jar")]
    if len(jars) != 1:
        parser.error("Build the current bootJar before measuring.")
    checksum = sha256_file(jars[0])
    env = app_environment(args.app_env)
    locations = "classpath*:/mapper/*.xml,classpath*:/mappers/*.xml"
    with tempfile.TemporaryDirectory(prefix="career-scroll-") as directory:
        root = Path(directory)
        sql = capture_scroll_sql(args.java, jars[0], env, root, locations)
        with start_server(args.java, jars[0], env, root, "scroll", locations, False) as (port, _):
            initial, _ = query(port, "legacy", {"size": 1})
            result = measure(port, args.runs, args.seed)
    result["companies"] = initial["totalElements"]
    if sha256_file(jars[0]) != checksum:
        raise RuntimeError("The JAR changed during the benchmark. Repeat with a stable build.")
    result["jar_sha256"] = checksum
    result["executed_scroll_sql"] = sql
    result["java"] = subprocess.check_output([str(args.java), "-version"], stderr=subprocess.STDOUT, text=True).splitlines()[0]
    args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf8")
    print(f"{result['measured_http_200']} measured responses passed for {result['companies']} companies")


if __name__ == "__main__":
    main()
