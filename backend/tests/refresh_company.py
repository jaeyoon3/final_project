"""Exercise the refresh HTTP contract using an isolated OpenDART server."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from datetime import datetime
from hashlib import sha256
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import json
from threading import Event, Thread
import time
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlsplit
from urllib.request import Request, urlopen
from zipfile import ZIP_DEFLATED, ZipFile


class DartFixture:
    def __init__(self, samsung_xml=None):
        self.mode = "report"
        self.calls = Counter()
        self.list_entered = Event()
        self.list_delay = 0
        self.receipt = "20260310002820" if samsung_xml else datetime.now().strftime("%Y%m%d") + "000001"
        self.title = "사업보고서 (2025.12)" if samsung_xml else "사업보고서 (시험)"
        self.xml = samsung_xml or (
            "<DOCUMENT><DOCUMENT-NAME>사업보고서</DOCUMENT-NAME><BODY><SECTION-1>"
            "<TITLE>1. 사업의 개요</TITLE><P>이 문단은 격리 통합 시험에서 사업보고서 원문과 "
            "출처가 그대로 보존되는지를 확인하기 위한 합성 자료입니다.</P></SECTION-1></BODY></DOCUMENT>"
        ).encode()

    def reply(self, path, args):
        assert args["crtfc_key"] == ["test-only"], "fixture must receive the test credential"
        if path == "/api/list.json":
            assert args["pblntf_ty"] == ["A"] and args["last_reprt_at"] == ["N"] and "pblntf_detail_ty" not in args
            assert args["page_no"] == ["1"] and args["bgn_de"][0] <= self.receipt[:8] <= args["end_de"][0]
            self.list_entered.set()
            time.sleep(self.list_delay)
            if self.mode in ("empty", "limited"):
                response = {"status": "013" if self.mode == "empty" else "020"}
            else:
                response = {"status": "000", "page_no": 1, "total_page": 1, "list": [{
                    "corp_code": args["corp_code"][0], "rcept_no": self.receipt,
                    "report_nm": self.title, "rcept_dt": self.receipt[:8],
                }]}
            return "application/json", json.dumps(response).encode()
        assert path == "/api/document.xml" and args["rcept_no"] == [self.receipt]
        if self.mode == "missing":
            return "application/xml", b"<result><status>014</status></result>"
        archive = BytesIO()
        with ZipFile(archive, "w", ZIP_DEFLATED) as z:
            z.writestr(self.receipt + ".xml", self.xml)
        return "application/zip", archive.getvalue()

    @contextmanager
    def serve(self):
        fixture = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def do_GET(self):
                target = urlsplit(self.path)
                fixture.calls[target.path] += 1
                mime, payload = fixture.reply(target.path, parse_qs(target.query))
                self.send_response(200)
                self.send_header("Content-Type", mime)
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                if fixture.mode == "stall":
                    self.wfile.write(payload[:1])
                    self.wfile.flush()
                    time.sleep(35)
                    payload = payload[1:]
                try:
                    self.wfile.write(payload)
                except (BrokenPipeError, ConnectionResetError):
                    pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                yield f"http://127.0.0.1:{server.server_port}/api/"
            finally:
                server.shutdown()
                thread.join()


def request_json(url, method="GET", timeout=12):
    try:
        with urlopen(Request(url, method=method), timeout=timeout) as response:
            return response.status, json.load(response)
    except HTTPError as error:
        return error.code, json.load(error)


def check_refresh(base_url, sql, dart):
    # Only called with the throwaway career_check database created by smoke_company.py.
    assert sql("SELECT DATABASE()").stdout.strip() == "career_check"
    sql("""INSERT INTO companies(corp_code, name, analysis_json) VALUES
           ('00126380','삼성전자',JSON_OBJECT('version',7,'summary','통합 시험용 직전 분석')),
           ('00000042','공시 상태 시험 법인',NULL)""")
    company = sql("SELECT company_id FROM companies WHERE corp_code='00126380'").stdout.strip()
    other = sql("SELECT company_id FROM companies WHERE corp_code='00000042'").stdout.strip()
    url = f"{base_url}/{company}"

    def post(company_url=url, timeout=12):
        status, body = request_json(company_url + "/refresh", "POST", timeout)
        assert status == 200, (status, body)
        return body

    def original(detail):
        with urlopen(urlsplit(base_url)._replace(path=detail["disclosures"][0]["originalUrl"]).geturl()) as r:
            return r.read()

    success = post()
    assert success["refreshStatus"] == "UPDATED" and success["refreshErrorCode"] is None
    assert success["lastSuccessfulAt"] and success["lastCheckedAt"]
    assert len(success["disclosures"]) == 1 and success["disclosures"][0]["rceptNo"] == dart.receipt
    assert success["analysis"] == {"version": 7, "summary": "통합 시험용 직전 분석"}
    assert dart.calls == {"/api/list.json": 1, "/api/document.xml": 1}
    cached = post()
    assert cached == dict(success, refreshStatus="CACHED") and sum(dart.calls.values()) == 2
    assert request_json(url) == (200, success)
    assert original(success) == dart.xml

    # The isolated server's cache expires after two seconds. Leave both timestamps untouched.
    time.sleep(2.1)
    dart.mode = "limited"
    dart.list_delay = 0.4
    dart.list_entered.clear()
    with ThreadPoolExecutor(max_workers=2) as callers:
        requests = [callers.submit(post) for _ in range(2)]
        assert dart.list_entered.wait(4)
        try:
            urlopen(Request(f"{base_url}/{other}/refresh", method="POST"), timeout=3).close()
            raise AssertionError("Expected local 429 while the single collection slot is occupied")
        except HTTPError as error:
            assert error.code == 429 and int(error.headers["Retry-After"]) > 0
            assert json.load(error)["code"] == "ERR_RATE_LIMITED"
        duplicates = [pending.result() for pending in requests]
    failure = duplicates[0]
    assert failure["refreshStatus"] == "FAILED" and failure["refreshErrorCode"] == "DART_020"
    assert duplicates[1] == failure
    assert dart.calls == {"/api/list.json": 2, "/api/document.xml": 1}
    assert failure["lastSuccessfulAt"] == success["lastSuccessfulAt"]
    assert datetime.fromisoformat(failure["lastCheckedAt"]) > datetime.fromisoformat(success["lastCheckedAt"])
    assert failure["disclosures"] == success["disclosures"] and failure["analysis"] == success["analysis"]
    assert request_json(url) == (200, failure)
    recovered_bytes = original(failure)
    assert recovered_bytes == dart.xml
    print("PASS 삼성전자 성공·캐시·동시 실패 1회, 성공 시각·분석·출처·원문 보존", flush=True)

    # A failure makes the next attempt eligible immediately.
    dart.list_delay = 0
    dart.mode = "report"
    recovery = post()
    assert recovery["refreshStatus"] == "UNCHANGED" and recovery["disclosures"] == success["disclosures"]
    assert recovery["refreshErrorCode"] is None
    assert dart.calls == {"/api/list.json": 3, "/api/document.xml": 2}
    receipt = dart.receipt
    prior_xml = dart.xml
    dart.xml = prior_xml + b"\n"
    time.sleep(2.1)
    conflict = post()
    assert conflict["refreshStatus"] == "FAILED" and conflict["refreshErrorCode"] == "DART_INTEGRITY_ERROR"
    assert conflict["lastSuccessfulAt"] == recovery["lastSuccessfulAt"]
    assert conflict["disclosures"] == recovery["disclosures"] and original(conflict) == prior_xml
    dart.xml = prior_xml
    dart.receipt = receipt[:-1] + str((int(receipt[-1]) + 1) % 10)
    revision = post()
    assert revision["refreshStatus"] == "UPDATED"
    assert {r["rceptNo"] for r in revision["disclosures"]} == {receipt, dart.receipt}

    first_errors = []
    for kind, code in [("limited", "DART_020"), ("missing", "DART_014")]:
        dart.mode = kind
        first = post(f"{base_url}/{other}")
        assert first["refreshStatus"] == "FAILED" and first["lastSuccessfulAt"] is None and not first["disclosures"]
        assert first["refreshErrorCode"] == code and request_json(f"{base_url}/{other}")[1] == first
        first_errors.append(first)
    dart.mode = "empty"
    empty = post(f"{base_url}/{other}")
    assert empty["refreshStatus"] == "UNCHANGED" and empty["refreshErrorCode"] is None
    assert empty["lastSuccessfulAt"] and empty["disclosures"] == []
    assert post(f"{base_url}/{other}")["refreshStatus"] == "CACHED"
    assert request_json(f"{base_url}/999999999/refresh", "POST")[0] == 404
    assert request_json(f"{base_url}/0/refresh", "POST")[0] == 400
    print("PASS 즉시 재시도·기존 접수번호 재사용·새 접수번호 보존·013 정상 빈 결과·014/020 실패·400/404", flush=True)

    dart.mode = "stall"
    time.sleep(2.1)
    started = time.monotonic()
    timed_out = post(f"{base_url}/{other}", timeout=37)
    elapsed = time.monotonic() - started
    assert elapsed < 32 and timed_out["refreshStatus"] == "FAILED", (round(elapsed, 2), timed_out)
    assert timed_out["refreshErrorCode"] == "DART_TIMEOUT"
    assert timed_out["lastSuccessfulAt"] == empty["lastSuccessfulAt"]
    print(f"PASS 지연된 본문 수신 중단 및 마지막 성공본 보존 ({elapsed:.2f}초)", flush=True)
    return {"success": success, "cached": cached, "failure": failure, "retry": recovery,
            "firstFailures": first_errors, "noFilings": empty, "integrityFailure": conflict, "timeout": timed_out,
            "fixtureProviderStatus": "020", "byteLength": len(recovered_bytes),
            "beforeSha256": sha256(dart.xml).hexdigest(), "afterSha256": sha256(recovered_bytes).hexdigest(),
            "timeoutSeconds": round(elapsed, 2)}
