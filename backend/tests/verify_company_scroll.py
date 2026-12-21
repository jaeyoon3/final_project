"""Compare OFFSET and cursor navigation on a disposable MySQL database and the built Boot JAR."""
import argparse
import base64
from contextlib import ExitStack
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
from urllib.parse import urlencode
from urllib.request import urlopen

from smoke_company import free_port, get_json, main as with_mysql, run_server, wait_until


def jar_hash(file):
    digest = hashlib.sha256()
    with Path(file).open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verify(work, sql, java, env, output, screenshots, before_jar):
    env.update(JWT_SECRET_BASE64=base64.b64encode(os.urandom(48)).decode(),
               SERVER_ADDRESS="127.0.0.1", GUIDE_STORAGE_ROOT=str(work / "documents"))
    base = "http://127.0.0.1:" + env["SERVER_PORT"]
    page_path = "/api/v1/companies"
    scroll_path = page_path + "/scroll"
    query = {"keyword": "가상산업", "size": 1}
    observations = []

    def ready(address):
        try:
            with urlopen(address + "/v3/api-docs", timeout=2) as response:
                return response.status == 200
        except OSError:
            return False

    def read(tag, path, params, expected_status=200):
        address = before if path == page_path else base
        request = path + "?" + urlencode(params)
        status, body = get_json(address + request)
        assert status == expected_status, (tag, status, body)
        if before_jar and path == page_path:
            assert (status, body) == get_json(base + request), "Legacy endpoint differs on the updated JAR"
        # The report records the boundary and HTTP contract. The opaque token belongs to this run.
        sample = {key: value for key, value in body.items() if key != "nextCursor"}
        if path == scroll_path and status == 200:
            assert set(body) == {"items", "hasNext", "nextCursor"}
            assert isinstance(body["hasNext"], bool)
            if body["hasNext"]:
                assert isinstance(body["nextCursor"], str) and body["nextCursor"]
            else:
                assert body["nextCursor"] is None
            sample["nextCursorPresent"] = body["nextCursor"] is not None
        observations.append({"scenario": tag, "path": path,
                             "query": {k: v if k != "cursor" else "(supplied)" for k, v in params.items()},
                             "http": status, "response": sample})
        if screenshots:
            command = ["node", str(Path(__file__).with_name("capture_company_scroll.cjs"))]
            payload = {"base": address, "path": path, "params": params, "status": status,
                       "expected": body, "file": str(screenshots / (tag + ".png"))}
            subprocess.run(command, input=json.dumps(payload), text=True, check=True)
        return body

    sql("""INSERT INTO companies(company_id,name,corp_code,region_code) VALUES
            (73,'가상산업','00000073','26'),(72,'가상산업','00000072','11'),
            (71,'가상산업','00000071','11')""")
    with ExitStack() as stack:
        app = stack.enter_context(run_server(java, work / "app.log", env))
        wait_until(lambda: ready(base), app, work / "app.log")
        before = base
        if before_jar:
            before_port = free_port()
            before = "http://127.0.0.1:" + str(before_port)
            old_app = stack.enter_context(run_server([java[0], "-jar", str(before_jar.resolve())],
                work / "before.log", {**env, "SERVER_PORT": str(before_port)}))
            wait_until(lambda: ready(before), old_app, work / "before.log")
        first_old = read("cursor-01-offset-first", page_path, {**query, "page": 0})
        first = read("cursor-02-scroll-first", scroll_path, query)
        assert set(first_old) == {"items", "page", "size", "totalElements"}
        assert first_old["items"] == first["items"] and first["items"][0]["companyId"] == 71
        assert (first_old["totalElements"], first["hasNext"]) == (3, True)

        sql("INSERT INTO companies(company_id,name,corp_code,region_code) VALUES (74,'0가상산업','00000074','11')")
        order = list(map(int, sql("SELECT company_id FROM companies ORDER BY name,company_id").stdout.splitlines()))
        assert order == [74, 71, 72, 73]
        old_next = read("cursor-03-offset-next", page_path, {**query, "page": 1})
        following = read("cursor-04-scroll-next", scroll_path, {**query, "cursor": first["nextCursor"]})
        assert (old_next["items"][0]["companyId"], old_next["totalElements"]) == (71, 4)
        assert following["items"][0]["companyId"] == 72 and following["hasNext"]
        last = read("cursor-05-scroll-end", scroll_path, {**query, "cursor": following["nextCursor"]})
        assert last["items"][0]["companyId"] == 73 and not last["hasNext"]

        for tag, params in [
                ("cursor-06-scroll-filter-change", {**query, "region": "11", "cursor": first["nextCursor"]}),
                ("cursor-07-scroll-invalid", {**query, "cursor": "invalid-cursor"})]:
            error = read(tag, scroll_path, params, 400)
            assert (error["code"], error["field"], error["retryable"]) == ("ERR_INVALID_INPUT", "cursor", False)
        empty = read("cursor-08-scroll-empty", scroll_path, {"keyword": "검색결과없는가상법인", "size": 1})
        assert empty["items"] == [] and not empty["hasNext"]
    report = {"scope": "Disposable local MySQL with ordered insert between the first and next requests",
              "legacyCapturedFromPreviousJar": before_jar is not None,
              "legacyMatchesUpdatedJar": True if before_jar else None,
              "jarSha256": {"legacy": jar_hash(before_jar or java[-1]), "updated": jar_hash(java[-1])},
              "databaseOrderAfterInserting74": order,
              "cases": observations, "screenshotsVerified": bool(screenshots)}
    output.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print("PASS · OFFSET 71 → 71 · cursor 71 → 72 → 73 · cursor errors 400 · empty result", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--before-jar", type=Path, help="Optional previous boot JAR to verify the legacy responses independently")
    parser.add_argument("--screenshots", type=Path, help="Optional directory for real Swagger UI captures (Node/Playwright)")
    args = parser.parse_args()
    if args.screenshots:
        args.screenshots.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="cursor-verify-") as temp:
        with_mysql(Path(temp), check_fn=lambda work, sql, java, env, _: verify(
            work, sql, java, env, args.out, args.screenshots, args.before_jar))
