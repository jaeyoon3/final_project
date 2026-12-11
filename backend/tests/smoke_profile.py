"""Prove exact legal-entity matching and fallback against isolated MySQL and loopback provider fixtures."""
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import sys
import tempfile
from threading import Thread
from urllib.error import URLError
from urllib.parse import parse_qs, urlsplit
from urllib.request import Request, urlopen

import smoke_company as harness


class Providers:
    corp = "00000001"
    registration = "1101111234567"
    dart = {"status": "000", "corp_name": "원장회사", "corp_code": corp, "jurir_no": "110111-1234567",
            "adres": "서울 시험로 1", "induty_code": "264", "hm_url": "example.invalid", "est_dt": "19990201"}
    row = {"crno": registration, "corpNm": "원장회사 주식회사", "fssCorpUnqNo": corp,
           "sicNm": "전자", "enpMainBizNm": "전자부품", "lastOpegDt": "20250501"}
    rows = []
    status = "00"
    calls = 0

    def response(self, path):
        parts = urlsplit(path)
        params = parse_qs(parts.query)
        if parts.path == "/api/company.json":
            assert params == {"crtfc_key": ["test-only"], "corp_code": [self.corp]}
            return self.dart
        assert parts.path == "/fsc/getCorpOutline_V2"
        assert set(params) == {"ServiceKey", "crno", "resultType", "pageNo", "numOfRows"}
        assert params["ServiceKey"] == ["test+only=/"] and params["crno"] == [self.registration]
        assert params["resultType"] == ["json"] and params["numOfRows"] == ["100"]
        self.calls += 1
        page = int(params["pageNo"][0])
        rows = self.rows[100 * (page - 1):100 * page]
        return {"response": {"header": {"resultCode": self.status},
                             "body": {"totalCount": str(len(self.rows)), "pageNo": str(page),
                                      "items": {"item": rows if len(rows) != 1 else rows[0]}}}}

    @contextmanager
    def run(self):
        fixture = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                payload = json.dumps(fixture.response(self.path)).encode()
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

            def log_message(self, fmt, *args):
                pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                yield f"http://127.0.0.1:{server.server_port}"
            finally:
                server.shutdown()
                thread.join()


def check(work, sql, java, env, unused):
    fixture = Providers()
    sql("INSERT INTO companies(company_id,corp_code,name) VALUES (1,'00000001','원장회사')")
    server = "http://127.0.0.1:" + env["SERVER_PORT"]
    url = server + "/api/v1/companies/1/profile"

    def ready():
        try:
            return harness.get_json(url)[0] == 200
        except (OSError, URLError):
            return False

    def refresh():
        with urlopen(Request(url + "/refresh", method="POST"), timeout=10) as response:
            data = json.load(response)
            assert response.status == 200 and harness.get_json(url)[1] == data
            return data

    with fixture.run() as provider:
        settings = {**env, "OPENDART_API_KEY": "dart-fixture", "FSC_API_KEY": "fsc+fixture=/",
                    "COMPANY_DART_BASE_URL": provider + "/api/", "COMPANY_FSC_BASE_URL": provider + "/fsc/"}
        log = work / "profile.log"
        with harness.run_server(java, log, settings) as app:
            harness.wait_until(ready, app, log)
            assert harness.get_json(url)[1]["dartStatus"] == "NOT_CHECKED" and fixture.calls == 0
            assert harness.get_json(url.replace("/1/", "/0/"))[0] == 400
            assert harness.get_json(url.replace("/1/", "/99/"))[0] == 404
            docs = harness.get_json(server + "/v3/api-docs")[1]["paths"]
            assert docs["/api/v1/companies/{companyId}/profile"]["get"]["operationId"] == "getCompanyProfile"
            assert docs["/api/v1/companies/{companyId}/profile/refresh"]["post"]["operationId"] == "refreshCompanyProfile"

            other = {**fixture.row, "crno": "1101119999999", "corpNm": "원장회사"}
            fixture.rows = [other] * 100 + [fixture.row, {**fixture.row, "lastOpegDt": "20240402", "corpNm": "구상호"}]
            first = refresh()
            assert first["dartStatus"] == "DART_SAVED" and first["fscStatus"] == "FSC_MATCHED" and fixture.calls == 2
            assert first["dart"]["profile"]["registrationNumber"] == fixture.registration
            assert first["fsc"]["profile"]["legalName"] == "원장회사 주식회사"
            assert first["fsc"]["profile"]["lastOpenedOn"] == "2025-05-01"
            assert sql("SELECT address,homepage,industry_code FROM companies").stdout.strip() == "서울 시험로 1\thttps://example.invalid\t264"
            assert refresh()["fsc"] == first["fsc"]
            assert sql("SELECT COUNT(*) FROM company_sources").stdout.strip() == "2"
            print("PASS DART 식별·금융위 다중 페이지 법인등록번호 일치·최신 개방 자료 선택·출처 저장 및 중복 방지", flush=True)

            for rows, status in [
                ([other], "FSC_UNMATCHED"),
                ([fixture.row, {**fixture.row, "corpNm": "동일 날짜 상충"}], "FSC_AMBIGUOUS"),
                ([{**fixture.row, "lastOpegDt": "20240501"}], "FSC_STALE"),
                ([{**fixture.row, "fssCorpUnqNo": "00009999"}], "FSC_ID_MISMATCH"),
                ([{**fixture.row, "lastOpegDt": "50000101"}], "FSC_INVALID_DATE")]:
                fixture.rows = rows
                data = refresh()
                assert data["fscStatus"] == status and data["fsc"] == first["fsc"], (status, data)
            fixture.status = "22"
            assert refresh()["fscStatus"] == "FSC_22"
            fixture.status = "00"
            fixture.rows = [{**fixture.row, "lastOpegDt": "2025-06-01", "sicNm": "신규 업종"}]
            latest = refresh()
            assert latest["fscStatus"] == "FSC_MATCHED"
            assert latest["fsc"]["sourceId"] != first["fsc"]["sourceId"]
            assert sql("SELECT COUNT(*) FROM company_sources").stdout.strip() == "3"
            saved_dart = fixture.dart
            fixture.dart = {"status": "020"}
            data = refresh()
            assert data["dartStatus"] == "DART_020" and data["fscStatus"] == "FSC_SKIPPED"
            assert data["dart"] == latest["dart"] and data["fsc"] == latest["fsc"]
            before = fixture.calls
            fixture.dart = {**saved_dart, "jurir_no": "1201111234567"}
            data = refresh()
            assert data["dartStatus"] == "DART_ID_MISMATCH" and data["fscStatus"] == "FSC_SKIPPED"
            assert fixture.calls == before and data["dart"] == latest["dart"] and data["fsc"] == latest["fsc"]
            fixture.dart = saved_dart
            print("PASS 동명 타법인·동일 날짜 충돌·과거본·오류·미래 날짜를 구분하고 마지막 성공본 보존", flush=True)

        with harness.run_server(java, log, {**settings, "FSC_API_KEY": ""}) as app:
            harness.wait_until(ready, app, log)
            before = fixture.calls
            data = refresh()
            assert data["dartStatus"] == "DART_SAVED" and data["fscStatus"] == "FSC_NOT_CONFIGURED"
            assert data["fsc"] == latest["fsc"] and fixture.calls == before
            print("PASS 별도 금융위 키 미설정 시 DART 저장·이전 금융위 성공본 유지", flush=True)


if __name__ == "__main__":
    jar = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else None
    with tempfile.TemporaryDirectory(prefix="career-profile-", dir="/tmp") as directory:
        harness.main(Path(directory), jar, check_fn=check)
