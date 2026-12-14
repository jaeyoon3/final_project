"""Check the search-to-disclosure flow against isolated MySQL and loopback providers."""
import argparse
import contextlib
import json
import tempfile
import threading
from dataclasses import dataclass
from datetime import date, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
from pathlib import Path
from urllib.error import URLError
from urllib.parse import urlencode, urljoin
from urllib.request import urlopen
from zipfile import ZIP_DEFLATED, ZipFile

from refresh_company import DartFixture, request_json
from smoke_company import main as run_isolated, run_server, wait_until


@dataclass(frozen=True)
class Filing:
    receipt: str
    title: str
    excerpt: str
    remark: str = ""

    def xml(self):
        return (f"<DOCUMENT><DOCUMENT-NAME>분기보고서</DOCUMENT-NAME><BODY><SECTION-1>"
                f"<TITLE>1. 사업의 개요</TITLE><P>{self.excerpt}</P>"
                "</SECTION-1></BODY></DOCUMENT>").encode()


class PeriodicFilings(DartFixture):
    def __init__(self):
        super().__init__()
        today = date.today()

        def number(days):
            return (today - timedelta(days=days)).strftime("%Y%m%d") + "000001"

        periods = [f"{year}.{month:02d}" for year in range(today.year - 2, today.year + 1)
                   for month in (3, 9) if date(year, month, 31 if month == 3 else 30) < today - timedelta(days=30)]
        prior, period = periods[-2:]
        title = f"분기보고서 ({period})"
        self.first = Filing(number(10), f"분기보고서 ({prior})", "가상기업은 시험용 기기를 국내 1곳에서 생산하고 있습니다.")
        self.intervening = Filing(number(7), title, "가상기업은 시험용 기기를 국내 2곳에서 생산하고 있습니다.", "정")
        self.corrected = Filing(number(3), "[기재정정]" + title, "가상기업은 시험용 기기를 국내 3곳에서 생산하고 있습니다.")
        self.followup = Filing(number(1), "[기재정정]" + title, "가상기업은 시험용 기기를 국내 4곳에서 생산하고 있습니다.")
        self.attachment = Filing(number(0)[:-1] + "2", "[첨부정정]" + title, self.followup.excerpt)
        self.same_passages = Filing(number(0)[:-1] + "3", "[기재정정]" + title, self.followup.excerpt)
        self.withdrawn = Filing(number(0), title, "철회된 공시는 최신의 유효한 보고서로 선택하면 안 됩니다.", "철")
        self.filings = [self.first]
        self.documents = []

    def reply(self, path, args):
        assert args["crtfc_key"] == ["test-only"]
        if path == "/api/list.json":
            assert args["corp_code"] == ["00000051"], "only the selected legal entity should be refreshed"
            assert args["pblntf_ty"] == ["A"] and args.get("last_reprt_at", ["N"]) == ["N"]
            assert "pblntf_detail_ty" not in args and args["page_no"] == ["1"]
            if self.mode == "limited":
                return "application/json", b'{"status":"020"}'
            rows = [{"corp_code": "00000051", "rcept_no": f.receipt, "rcept_dt": f.receipt[:8],
                     "report_nm": f.title, "rm": f.remark} for f in self.filings]
            return "application/json", json.dumps({"status": "000", "page_no": 1, "total_page": 1,
                                                   "total_count": len(rows), "list": rows}).encode()
        assert path == "/api/document.xml"
        receipt = args["rcept_no"][0]
        report = next(f for f in self.filings if f.receipt == receipt)
        self.documents.append(receipt)
        archive = BytesIO()
        with ZipFile(archive, "w", ZIP_DEFLATED) as contents:
            contents.writestr(receipt + ".xml", report.xml())
        return "application/zip", archive.getvalue()


def check_evidence(base, company_id, cited, filing):
    assert cited["rceptNo"] == filing.receipt and cited["summary"], cited
    assert cited["sourceUrl"] == "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + filing.receipt
    original = f"/api/v1/companies/{company_id}/disclosures/{cited['sourceId']}/original"
    with urlopen(urljoin(base, original), timeout=5) as response:
        assert response.status == 200 and response.read() == filing.xml()


def stored_guide_fields(sql, company_id, receipt):
    # HEX preserves Korean text and embedded newlines through mysql's batch output.
    value = sql(f"""SELECT HEX(JSON_ARRAY(source_id, summary, change_summary))
                    FROM company_sources WHERE company_id={company_id}
                      AND source_type='DART_REPORT' AND external_key='{receipt}'""").stdout.strip()
    assert value, (company_id, receipt)
    return json.loads(bytes.fromhex(value))


def check_guide_fields(sql, company_id, comparison):
    current = comparison["current"]
    changes = "\n".join(issue["description"] for issue in comparison["issues"]) or None
    assert stored_guide_fields(sql, company_id, current["rceptNo"]) == [
        current["sourceId"], current["summary"], changes]


def check_legacy_backfill(sql, company_id, baseline, changed, pending_receipt):
    # The old service published snapshots but left the two guide columns empty.
    sql(f"""UPDATE company_sources SET summary=NULL,change_summary=NULL WHERE company_id={company_id}
              AND source_id IN ({baseline['current']['sourceId']},{changed['current']['sourceId']})""")
    # A snapshot whose embedded source belongs to a different company must not overwrite this row.
    receipt = changed["current"]["rceptNo"]
    sql(f"""INSERT INTO company_sources(company_id,source_type,external_key)
            VALUES (52,'DART_REPORT','{receipt}');
            INSERT INTO company_disclosure_comparisons(company_id,current_source_id,claimed_at,result_json)
            SELECT 52,LAST_INSERT_ID(),NOW(),result_json FROM company_disclosure_comparisons
            WHERE comparison_id={changed['comparisonId']}""")
    migration = (Path(__file__).resolve().parents[1] / "db/008-company-guide-report.sql").read_text()
    for _ in range(2):
        sql(migration)
        check_guide_fields(sql, company_id, baseline)
        check_guide_fields(sql, company_id, changed)
        assert stored_guide_fields(sql, company_id, pending_receipt)[1:] == [None, None]
        assert stored_guide_fields(sql, 52, receipt)[1:] == [None, None]


class ComparisonGms:
    def __init__(self, topics=("시험용 기기",)):
        self.calls = 0
        self.bad_output = False
        self.topics = topics

    @contextlib.contextmanager
    def serve(self):
        fixture = self

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                assert self.path == "/v1/responses" and self.headers["Authorization"] == "Bearer test-only"
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                supplied = json.loads(body["input"])
                assert supplied["responseFormat"] == "JSON"
                assert "시험용 기기" in supplied["current"][0]["text"]
                assert "시험용 기기" in supplied["previous"][0]["text"]
                fixture.calls += 1
                highlights = {"previousSummary": [0], "currentSummary": [0],
                              "issues": [{"topic": topic, "previous": 0, "current": 900 if fixture.bad_output else 0}
                                         for topic in fixture.topics]}
                body = json.dumps({"status": "completed", "output": [{"type": "message", "content": [
                    {"type": "output_text", "text": json.dumps(highlights, ensure_ascii=False)}]}]}).encode()
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *args):
                pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                yield f"http://127.0.0.1:{server.server_port}/v1/responses"
            finally:
                server.shutdown()
                thread.join()


def check_flow(work, sql, java, env, _):
    assert sql("SELECT DATABASE()").stdout.strip() == "career_check"
    name = "공시비교 실습법인"
    sql(f"INSERT INTO companies (company_id,corp_code,name) VALUES "
        f"(51,'00000051','{name}'),(52,'00000052','{name}')")
    base = "http://127.0.0.1:" + env["SERVER_PORT"] + "/api/v1/companies"
    trace = []
    dart = PeriodicFilings()
    gms = ComparisonGms(("시험용 기기", "국내"))

    def snapshot(label, method, url, status=200):
        actual, body = request_json(url, method)
        event = {"case": label, "method": method, "path": url.removeprefix(base) or "/",
                 "http": actual, "body": body, "listCalls": dart.calls["/api/list.json"],
                 "downloadedReceipts": list(dart.documents), "gmsCalls": gms.calls}
        trace.append(event)
        assert actual == status, (label, actual, body)
        return body

    def ready():
        try:
            return request_json(base)[0] == 200
        except (OSError, URLError):
            return False

    with dart.serve() as supplier, gms.serve() as ai, run_server(java, work / "comparison.log", {
        **env, "COMPANY_DART_BASE_URL": supplier, "OPENDART_API_KEY": "test-only",
        "COMPANY_GMS_RESPONSES_URL": ai, "GMS_API_KEY": "unused-fixture-value",
    }) as app:
        wait_until(ready, app, work / "comparison.log")

        page = snapshot("동명 검색", "GET", base + "?" + urlencode({"keyword": name}))
        assert {c["corpCode"] for c in page["items"]} == {"00000051", "00000052"}
        company = next(c["companyId"] for c in page["items"] if c["corpCode"] == "00000051")
        assert not dart.calls and not gms.calls
        url = f"{base}/{company}"
        select = url + "/select"
        history = url + "/disclosure-comparisons"

        first = snapshot("최초 기업 선택", "POST", select)
        baseline = first["comparison"]
        assert first["companyId"] == company and baseline["assessment"] == "BASELINE"
        assert baseline["previous"] is None and baseline["issues"] == []
        check_evidence(base, company, baseline["current"], dart.first)
        check_guide_fields(sql, company, baseline)
        assert dart.documents == [dart.first.receipt] and not gms.calls

        same = snapshot("같은 기업 재선택", "POST", select)
        assert same["comparison"] == baseline
        assert dart.calls["/api/list.json"] == 2 and dart.documents == [dart.first.receipt] and not gms.calls

        # A regular filing and a corrected filing arrived between the two searches. A later withdrawn
        # row is deliberately present to check that it cannot replace the latest usable evidence.
        dart.filings = [dart.withdrawn, dart.corrected, dart.intervening, dart.first]
        new = snapshot("신규·정정 접수 후 선택", "POST", select)
        changed = new["comparison"]
        assert new["refreshErrorCode"] is None and new["comparisonErrorCode"] is None, new
        assert changed["comparisonId"] != baseline["comparisonId"]
        assert changed["assessment"] == "CHANGES_REPORTED"
        assert [i["topic"] for i in changed["issues"]] == list(gms.topics)
        assert changed["previous"]["summary"] == baseline["current"]["summary"]
        check_guide_fields(sql, company, changed)
        check_guide_fields(sql, company, baseline)
        check_evidence(base, company, changed["previous"], dart.first)
        check_evidence(base, company, changed["current"], dart.corrected)
        issue = changed["issues"][0]
        assert issue["topic"] == "시험용 기기"
        assert issue["previousEvidence"]["quote"] in dart.first.excerpt
        assert issue["currentEvidence"]["quote"] in dart.corrected.excerpt
        assert "1곳" in issue["previousEvidence"]["quote"] and "3곳" in issue["currentEvidence"]["quote"]
        assert dart.documents == [dart.first.receipt, dart.corrected.receipt] and gms.calls == 1

        cache = snapshot("정정본 재선택", "POST", select)
        assert cache["comparison"] == changed
        check_guide_fields(sql, company, changed)
        assert dart.calls["/api/list.json"] == 4 and len(dart.documents) == 2 and gms.calls == 1

        dart.mode = "limited"
        failure = snapshot("DART 020 장애", "POST", select)
        assert failure["refreshStatus"] == "FAILED" and failure["refreshErrorCode"] == "DART_020"
        assert failure["comparisonStatus"] == "SKIPPED" and failure["comparisonErrorCode"] is None
        assert failure["comparison"] == changed and failure["lastSuccessfulAt"] == cache["lastSuccessfulAt"]
        check_guide_fields(sql, company, changed)
        assert dart.calls["/api/list.json"] == 5 and len(dart.documents) == 2 and gms.calls == 1

        saved = snapshot("갱신 실패 후 비교 상세", "GET", history + "/" + str(changed["comparisonId"]))
        assert saved == changed
        pin = snapshot("고정된 최초 기준본", "GET", history + "/" + str(baseline["comparisonId"]))
        assert pin == baseline
        versions = snapshot("비교 이력 조회", "GET", history)
        assert [v["comparisonId"] for v in versions] == [changed["comparisonId"], baseline["comparisonId"]]
        snapshot("다른 기업 ID로 비교 접근", "GET",
                 f"{base}/52/disclosure-comparisons/{changed['comparisonId']}", 404)
        assert dart.calls["/api/list.json"] == 5 and len(dart.documents) == 2 and gms.calls == 1
        # The filing can already be stored when the model fails. A retry must still use the last
        # successful comparison as its baseline instead of pretending the new pair was analyzed.
        dart.mode = "report"
        dart.filings.insert(1, dart.followup)
        gms.bad_output = True
        rejected = snapshot("모델 근거 번호 오류", "POST", select)
        assert rejected["comparisonStatus"] == "FAILED" and rejected["comparisonErrorCode"], rejected
        assert rejected["comparison"] == changed
        assert snapshot("모델 실패 후 이력", "GET", history) == versions
        assert dart.documents == [dart.first.receipt, dart.corrected.receipt, dart.followup.receipt]
        assert gms.calls == 2
        check_guide_fields(sql, company, changed)
        assert stored_guide_fields(sql, company, dart.followup.receipt)[1:] == [None, None]
        check_legacy_backfill(sql, company, baseline, changed, dart.followup.receipt)
        gms.bad_output = False
        retried = snapshot("같은 접수번호 분석 재시도", "POST", select)
        third = retried["comparison"]
        assert retried["comparisonErrorCode"] is None and third["assessment"] == "CHANGES_REPORTED"
        assert third["comparisonId"] not in (baseline["comparisonId"], changed["comparisonId"])
        assert third["previous"]["summary"] == changed["current"]["summary"]
        check_evidence(base, company, third["previous"], dart.corrected)
        check_evidence(base, company, third["current"], dart.followup)
        check_guide_fields(sql, company, third)
        assert dart.calls["/api/list.json"] == 7 and len(dart.documents) == 3 and gms.calls == 3
        assert snapshot("재시도 후 고정된 이전 버전", "GET", history + "/" + str(changed["comparisonId"])) == changed
        # Attachment-only corrections leave the current body comparison in place.
        dart.filings.insert(0, dart.attachment)
        attachment = snapshot("첨부만 정정·본문 비교 재사용", "POST", select)
        assert attachment["comparison"] == third and attachment["comparisonStatus"] == "CACHED"
        assert dart.calls["/api/list.json"] == 8 and len(dart.documents) == 3 and gms.calls == 3

        # A newly submitted body can also have the same compared business passage.
        dart.filings.insert(0, dart.same_passages)
        identical = snapshot("새 본문 공시·사업 문단 동일", "POST", select)["comparison"]
        assert identical["assessment"] == "NO_VERIFIED_CHANGE" and identical["issues"] == []
        check_evidence(base, company, identical["previous"], dart.followup)
        check_evidence(base, company, identical["current"], dart.same_passages)
        check_guide_fields(sql, company, identical)
        check_guide_fields(sql, company, third)
        assert identical["comparisonId"] != third["comparisonId"]
        assert dart.calls["/api/list.json"] == 9 and len(dart.documents) == 4 and gms.calls == 3
        print("PASS 동명 검색 → 선택 → 최초 기준본 → 재검색 → [기재정정] 1건으로 최신 공시와 이전 저장 공시 비교")
        print("PASS 철회 제외·양측 근거 원문 일치·이력 고정·동일 접수번호 원문 및 분석 재사용·020 장애 보존")
        print("PASS D 가이드 요약·변경 요약: 기준본·복수 이슈 순서·동일 문단·실패 보존·재시도·기존 데이터 보완")
        return {"fixture": "격리 MySQL · 가상 공시와 모의 DART/GMS. 실제 법인·실서비스 결과 아님.",
                "company": name, "corpCode": "00000051", "periodicFilings": [
                    {"receipt": f.receipt, "title": f.title, "remark": f.remark, "excerpt": f.excerpt}
                    for f in [dart.first, dart.intervening, dart.corrected, dart.followup, dart.withdrawn, dart.attachment, dart.same_passages]],
                "comparisonIds": [baseline["comparisonId"], changed["comparisonId"], third["comparisonId"],
                                  identical["comparisonId"]], "events": trace}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--evidence", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="career-disclosure-flow-", dir="/tmp") as temp:
        result = run_isolated(Path(temp), jar=args.jar, check_fn=check_flow)
    if args.evidence:
        args.evidence.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
