"""An existing source-only DB must retain its first successful summary across a failed upgrade."""
import json
import sys
import tempfile
from dataclasses import replace
from pathlib import Path
from urllib.error import URLError

from disclosure_flow import ComparisonGms, PeriodicFilings, check_guide_fields, stored_guide_fields
from refresh_company import request_json
from smoke_company import main as run_isolated, run_server, wait_until


def check_bootstrap(work, sql, java, env, _):
    assert sql("SELECT DATABASE()").stdout.strip() == "career_check"
    sql("INSERT INTO companies (company_id,corp_code,name) VALUES (51,'00000051','가상기업')")
    dart, gms = PeriodicFilings(), ComparisonGms()
    original = replace(dart.first, excerpt="가상기업은 시험용 기기를 국내 한 곳에서 생산하고 있습니다.")
    latest = replace(dart.corrected, excerpt="가상기업은 시험용 기기를 국내 세 곳에서 생산하고 있습니다.")
    # Before this feature, XML, a heading and one excerpt were the only stored evidence.
    metadata = json.dumps({"businessHeading": "1. 사업의 개요", "businessExcerpt": original.excerpt},
                          ensure_ascii=False).encode().hex()
    sql(f"""INSERT INTO company_sources(company_id,source_type,source_subtype,external_key,title,published_at,
                source_url,raw_data,structured_data) VALUES
            (51,'DART_REPORT','A003','{original.receipt}','{original.title}',STR_TO_DATE('{original.receipt[:8]}','%Y%m%d'),
             'https://dart.fss.or.kr/dsaf001/main.do?rcpNo={original.receipt}',
             CONVERT(X'{original.xml().hex()}' USING utf8mb4),CONVERT(X'{metadata}' USING utf8mb4))""")
    base = "http://127.0.0.1:" + env["SERVER_PORT"] + "/api/v1/companies/51"
    history = base + "/disclosure-comparisons"

    def ready():
        try:
            return request_json(history)[0] == 200
        except (OSError, URLError):
            return False

    with dart.serve() as supplier, gms.serve() as ai, run_server(java, work / "bootstrap.log", {
        **env, "COMPANY_DART_BASE_URL": supplier, "OPENDART_API_KEY": "test-only",
        "COMPANY_GMS_RESPONSES_URL": ai, "GMS_API_KEY": "test-only",
    }) as app:
        wait_until(ready, app, work / "bootstrap.log")
        dart.filings = [dart.intervening, original]
        gms.bad_output = True
        code, failed = request_json(base + "/select", "POST")
        assert code == 200 and failed["comparisonStatus"] == "FAILED", failed
        baseline = failed["comparison"]
        assert baseline["assessment"] == "BASELINE" and baseline["current"]["rceptNo"] == original.receipt
        check_guide_fields(sql, 51, baseline)
        assert stored_guide_fields(sql, 51, dart.intervening.receipt)[1:] == [None, None]
        assert len(request_json(history)[1]) == 1

        dart.filings.insert(0, latest)
        gms.bad_output = False
        code, success = request_json(base + "/select", "POST")
        assert code == 200 and success["comparisonStatus"] == "UPDATED", success
        compared = success["comparison"]
        assert compared["previous"] == baseline["current"] and compared["current"]["rceptNo"] == latest.receipt
        assert compared["assessment"] == "CHANGES_REPORTED" and len(compared["issues"]) == 1
        check_guide_fields(sql, 51, baseline)
        check_guide_fields(sql, 51, compared)
        issue = compared["issues"][0]
        assert "한 곳" in issue["previousEvidence"]["quote"] and "세 곳" in issue["currentEvidence"]["quote"]
        versions = request_json(history)[1]
        assert [r["currentRceptNo"] for r in versions] == [latest.receipt, original.receipt]
        assert request_json(history + "/" + str(baseline["comparisonId"]))[1] == baseline
        print("PASS 기존 저장 XML 기준 요약 생성·최초 GMS 실패·다음 접수에서도 중간 실패본 제외·한글 수량 근거")


if __name__ == "__main__":
    jar = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else None
    with tempfile.TemporaryDirectory(prefix="career-comparison-upgrade-", dir="/tmp") as temp:
        run_isolated(Path(temp), jar=jar, check_fn=check_bootstrap)
