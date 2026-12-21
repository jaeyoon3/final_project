"""Run against a disposable MySQL, a Spring Boot JAR, and a local GMS Responses fixture."""
import argparse
import contextlib
import hashlib
import json
import tempfile
import threading
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from smoke_company import main as run_isolated, run_server, wait_until


def request(url, post=False):
    try:
        with urlopen(Request(url, method="POST" if post else "GET"), timeout=12) as response:
            return response.status, json.load(response)
    except HTTPError as error:
        return error.code, json.load(error)


class Gms:
    def __init__(self):
        self.calls = 0
        self.mode = "ok"
        self.started = threading.Event()
        self.finish = threading.Event()

    @contextlib.contextmanager
    def serve(self):
        fixture = self

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                assert self.path == "/v1/responses" and self.headers["Authorization"] == "Bearer test-only"
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                assert body["model"] == "gpt-6.1-sol"
                evidence = json.loads(body["input"])
                assert evidence["responseFormat"] == "JSON"
                assert set(evidence) == {"company", "passages", "responseFormat"}
                passage = evidence["passages"][0]
                assert set(passage) == {"sourceId", "locator", "quote"}
                fixture.calls += 1
                mode = fixture.mode
                if mode == "delay":
                    fixture.started.set()
                    assert fixture.finish.wait(8)
                source_id = -1 if mode == "unknown" else passage["sourceId"]
                quote = "응답에 추가된 검증되지 않은 문장입니다." if mode == "badquote" else passage["quote"]
                text = json.dumps({"highlights": [{"sourceId": source_id, "quote": quote}]}, ensure_ascii=False)
                result = {"status": "completed", "output": [{"type": "message", "content": [
                    {"type": "output_text", "text": text}]}]}
                if mode == "incomplete":
                    result["status"] = "incomplete"
                encoded = json.dumps(result, ensure_ascii=False).encode()
                self.send_response(503 if mode == "unavailable" else 200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(encoded)))
                self.end_headers()
                self.wfile.write(encoded)

            def log_message(self, *args):
                pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                yield f"http://127.0.0.1:{server.server_port}/v1/responses"
            finally:
                fixture.finish.set()
                server.shutdown()
                thread.join(5)


def check_analysis(work, sql, java, env, _):
    sql("INSERT INTO companies(company_id,corp_code,name) VALUES "
        "(51,'00000051','분석 시험기업'), (52,'00000052','자료 없는 기업')")
    base = "http://127.0.0.1:" + env["SERVER_PORT"] + "/api/v1/companies"
    analyses = base + "/51/analyses"
    dart = "https://dart.fss.or.kr/dsaf001/main.do?rcpNo="
    gms = Gms()
    transcript = []

    def add_report(number, quote):
        receipt = f"202603{number:02d}000001"
        original = f"<DOCUMENT><TITLE>사업의 개요</TITLE><P>{quote}</P></DOCUMENT>".encode()
        sql("INSERT INTO company_sources(company_id,source_type,external_key,title,source_url,"
            "published_at,raw_data,structured_data) VALUES "
            f"(51,'DART_REPORT','{receipt}','사업보고서','{dart}{receipt}','2026-03-{number:02d}',"
            f"X'{original.hex()}',JSON_OBJECT('businessHeading','사업의 개요','businessExcerpt','{quote}',"
            f"'sourceSha256','{hashlib.sha256(original).hexdigest()}'))")
        return receipt

    def expect(url, status, post=False, code=None):
        actual, body = request(url, post)
        transcript.append({"method": "POST" if post else "GET", "path": url.removeprefix(base),
                           "status": actual, "body": body, "fixture": gms.mode, "providerCalls": gms.calls})
        assert actual == status and (code is None or body["code"] == code), (url, actual, body)
        return body

    def ready():
        try:
            return request(analyses)[0] == 200
        except (OSError, URLError):
            return False

    def history(count, latest):
        assert [row["version"] for row in expect(analyses, 200)] == list(range(count, 0, -1))
        assert expect(base + "/51", 200)["analysis"] == latest
        assert sql("SELECT COUNT(*) FROM company_analysis_versions WHERE version_num IS NULL").stdout.strip() == "0"

    def finance(receipt):
        current = {"fiscalYear": 2025, "scope": "CFS", "currency": "KRW", "unit": "원",
                   "periodStart": "2025-01-01", "periodEnd": "2025-12-31", "accountName": "매출액",
                   "amount": "123400000001234", "rceptNo": receipt, "sourceUrl": dart + receipt}
        previous = {**current, "fiscalYear": 2024, "amount": "9999000", "rceptNo": "20250310000001",
                    "sourceUrl": dart + "20250310000001", "periodStart": "2024-01-01", "periodEnd": "2024-12-31"}
        comparison = {"status": "PARTIAL", "scope": "CFS", "currentYear": 2025, "previousYear": 2024,
                      "metrics": [{"key": "REVENUE", "label": "매출액", "current": current, "previous": previous,
                                   "difference": None, "changePercent": None, "reason": None}]}
        data = json.dumps(comparison, ensure_ascii=False).encode()
        sql("INSERT INTO company_financial_comparisons (company_id,snapshot_hash,comparison_json,checked_at) "
            f"VALUES (51,'{hashlib.sha256(data).hexdigest()}',CONVERT(X'{data.hex()}' USING utf8mb4),NOW(6))")

    with gms.serve() as endpoint, run_server(java, work / "analysis.log", {
        **env, "COMPANY_GMS_RESPONSES_URL": endpoint, "GMS_API_KEY": "unused-fixture-value",
        "AI_MODEL": "",
    }) as app:
        wait_until(ready, app, work / "analysis.log")
        assert expect(analyses, 200) == []
        expect(base + "/52/analyses", 422, True, "ERR_ANALYSIS_NO_EVIDENCE")
        expect(base + "/404/analyses", 404, True, "ERR_NOT_FOUND")
        expect(base + "/0/analyses", 400, False, "ERR_INVALID_INPUT")
        expect(analyses + "/bad", 400, False, "ERR_INVALID_INPUT")
        expect(analyses + "/1", 404, False, "ERR_NOT_FOUND")
        assert gms.calls == 0
        quote = "첫 보고서에는 무선 장비를 제조한다고 기재했습니다."
        receipt = add_report(1, quote)
        first = expect(analyses, 201, True)
        assert first["summary"] == quote and first["asOfDate"] == "2026-03-01" and first["financialMetrics"] == []
        assert first["sources"][0]["quote"] == quote and first["sources"][0]["sourceUrl"] == dart + receipt
        assert first["sources"][0]["locator"] == "사업의 개요"
        assert expect(analyses, 200, True) == expect(analyses + "/1", 200) == first and gms.calls == 1
        history(1, first)
        receipt = add_report(2, "둘째 보고서는 장비 시험 설비의 운영 현황을 설명합니다.")
        for mode, status, code in [("badquote", 502, "ERR_AI_INVALID_RESULT"), ("unknown", 502, "ERR_AI_INVALID_RESULT"),
                                   ("incomplete", 502, "ERR_AI_INVALID_RESULT"), ("unavailable", 503, "ERR_AI_UNAVAILABLE")]:
            gms.mode = mode
            expect(analyses, status, True, code)
            history(1, first)

        with ThreadPoolExecutor(1) as pool:
            gms.mode = "delay"
            background = pool.submit(request, analyses, True)
            assert gms.started.wait(5)
            calls = gms.calls
            expect(analyses, 409, True, "ERR_ANALYSIS_IN_PROGRESS")
            assert gms.calls == calls and expect(analyses + "/1", 200) == first
            finance(receipt)
            gms.finish.set()
            status, stale = background.result(timeout=8)
            assert status == 409 and stale["code"] == "ERR_ANALYSIS_INPUT_CHANGED"
        history(1, first)
        gms.mode = "ok"
        second = expect(analyses, 201, True)
        assert second["version"] == 2 and second["companyAnalysisId"] != first["companyAnalysisId"]
        assert second["sources"][0]["rceptNo"] == receipt and first["sources"][0]["rceptNo"] != receipt
        current, previous = second["financialMetrics"]
        assert current["value"] == "123400000001234" and current["sourceId"] == second["sources"][0]["sourceId"]
        assert previous["sourceId"] is None and previous["financialSnapshotId"] == current["financialSnapshotId"]
        assert current["sourceUrl"] == dart + receipt and previous["scope"] == "CFS" and previous["fiscalYear"] == 2024
        assert expect(analyses + "/1", 200) == first and expect(analyses + "/2", 200) == second
        before = gms.calls
        assert expect(analyses, 200, True) == second and gms.calls == before
        history(2, second)
        print("PASS 분석 원문 인용·입력 멱등성·불변 버전·재무 스냅샷 출처·중복 생성 방지·변경 중 재검증", flush=True)
        print("PASS 400/404/422 및 409/502/503 실패에서 이전 분석·상세 보존, 실패 후 재시도", flush=True)
        return {"first": first, "second": second, "providerCalls": gms.calls, "staleResponse": stale,
                "transcript": transcript}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--evidence", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="career-analysis-", dir="/tmp") as directory:
        result = run_isolated(Path(directory), jar=args.jar, check_fn=check_analysis)
    if args.evidence:
        args.evidence.write_text(json.dumps(result, ensure_ascii=False, indent=2))
