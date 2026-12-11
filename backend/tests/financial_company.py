"""Verify annual comparisons with a loopback DART supplier and a throwaway MySQL instance."""
import argparse
from datetime import datetime
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from zoneinfo import ZoneInfo

import smoke_company
from refresh_company import DartFixture, request_json


class FinancialFixture(DartFixture):
    year = datetime.now(ZoneInfo("Asia/Seoul")).year - 1

    def reply(self, path, args):
        assert path == "/api/fnlttSinglAcnt.json"
        assert args["crtfc_key"] == ["test-only"] and args["corp_code"] == ["00126380"]
        assert args["reprt_code"] == ["11011"]
        year = int(args["bsns_year"][0])
        if self.mode == "limited":
            body = {"status": "020"}
        elif year > self.year or self.mode == "empty":
            body = {"status": "013"}
        else:
            assert year in (self.year, self.year - 1)
            latest = year == self.year
            scopes = ["CFS", "OFS"]
            if self.mode == "fallback" and not latest:
                scopes = ["OFS"]
            if self.mode == "mixed":
                scopes = ["CFS" if latest else "OFS"]
            currency = "USD" if self.mode == "currency" and latest else "KRW"
            start = "07.01" if self.mode == "short" and latest else "01.01"
            rows = []
            for scope in scopes:
                amounts = ["900,719,925,474,099,301", "100"] if latest else ["0", "30"]
                if self.mode == "corrected" and latest:
                    amounts[0] = "900,719,925,474,099,302"
                for name, amount in zip(["수익(매출액)", "영업이익(손실)"], amounts):
                    rows.append({
                        "stock_code": "005930", "bsns_year": str(year), "reprt_code": "11011",
                        "sj_div": "IS", "fs_div": scope, "currency": currency, "account_nm": name,
                        "thstrm_amount": amount, "thstrm_dt": f"{year}.{start} ~ {year}.12.31",
                        "rcept_no": f"{year + 1}0310000001"
                    })
            body = {"status": "000", "list": rows}
        return "application/json", json.dumps(body, ensure_ascii=False).encode()


def check(work, sql, java, env, _unused):
    assert sql("SELECT DATABASE()").stdout.strip() == "career_check"
    sql("INSERT INTO companies(corp_code,name) VALUES ('00126380','삼성전자');")
    company = sql("SELECT company_id FROM companies WHERE corp_code='00126380'").stdout.strip()
    url = f"http://127.0.0.1:{env['SERVER_PORT']}/api/v1/companies"
    endpoint = f"{url}/{company}/financials"

    def ready():
        try:
            return request_json(url)[0] == 200
        except OSError:
            return False

    def expire():
        sql("UPDATE company_financial_comparisons SET checked_at = checked_at - INTERVAL 26 HOUR")

    def post():
        status, body = request_json(endpoint + "/refresh", method="POST")
        assert status == 200, (status, body)
        return body

    fixture = FinancialFixture()
    log = work / "finance.log"
    with fixture.serve() as provider, smoke_company.run_server(java, log, {
        **env, "COMPANY_DART_BASE_URL": provider, "OPENDART_API_KEY": "test-only"
    }) as server:
        smoke_company.wait_until(ready, server, log)
        spec = request_json(f"http://127.0.0.1:{env['SERVER_PORT']}/v3/api-docs")[1]
        route = spec["paths"]["/api/v1/companies/{companyId}/financials"]["get"]
        view = route["responses"]["200"]["content"]["application/json"]["schema"]["$ref"]
        schemas = spec["components"]["schemas"]
        assert view.endswith("/CompanyFinancialView")
        assert schemas["CompanyFinancialView"]["properties"]["comparison"]["$ref"].endswith("/CompanyFinancialComparison")
        assert schemas["CompanyFinancialComparison"]["properties"]["metrics"]["items"]["$ref"].endswith("/CompanyFinancialMetric")
        assert all(schemas["CompanyFinancialMetric"]["properties"][term]["$ref"].endswith("/CompanyFinancialPoint") for term in ("current", "previous"))
        assert request_json(f"{url}/999999/financials")[0] == 404
        assert request_json(f"{url}/0/financials/refresh", method="POST")[0] == 400
        assert request_json(endpoint)[1]["refreshStatus"] == "NOT_CHECKED"
        first = post()
        assert first["refreshStatus"] == "UPDATED", first
        data = first["comparison"]
        year = fixture.year
        assert (data["currentYear"], data["previousYear"], data["scope"], data["status"]) == (year, year - 1, "CFS", "COMPARABLE")
        revenue, profit = data["metrics"]
        assert revenue["key"] == "REVENUE" and revenue["difference"] == "900719925474099301"
        assert revenue["reason"] == "ZERO_BASE" and revenue.get("changePercent") is None
        assert profit["key"] == "OPERATING_PROFIT" and profit["difference"] == "70" and profit["changePercent"] == "233.33"
        for field, sample_year in (("current", year), ("previous", year - 1)):
            p = profit[field]
            assert (p["periodStart"], p["periodEnd"], p["currency"], p["unit"]) == (f"{sample_year}-01-01", f"{sample_year}-12-31", "KRW", "원")
            assert p["rceptNo"] == f"{sample_year + 1}0310000001" and p["sourceUrl"].endswith("rcpNo=" + p["rceptNo"])
        count = fixture.calls.copy()
        assert request_json(endpoint)[1]["comparison"] == data and post()["refreshStatus"] == "CACHED"
        assert fixture.calls == count
        expire()
        fixture.mode = "limited"
        failed = post()
        assert (failed["refreshStatus"], failed["refreshErrorCode"]) == ("FAILED", "DART_020")
        assert (failed["snapshotId"], failed["comparison"]) == (first["snapshotId"], data)
        assert request_json(endpoint)[1]["comparison"] == data
        fixture.mode = "empty"
        missing = post()
        assert missing["refreshStatus"] == "NO_NEW_DATA" and missing["snapshotId"] == first["snapshotId"]
        fixture.mode = "report"
        assert post()["refreshStatus"] == "UNCHANGED"
        assert sql("SELECT COUNT(*) FROM company_financial_comparisons").stdout.strip() == "1"
        expire()
        fixture.mode = "corrected"
        corrected = post()
        assert corrected["snapshotId"] != first["snapshotId"]
        assert corrected["comparison"]["metrics"][0]["current"]["amount"] == "900719925474099302"
        expire()
        fixture.mode = "fallback"
        fallback = post()["comparison"]
        assert (fallback["scope"], fallback["status"]) == ("OFS", "COMPARABLE")
        for mode, reason in (("mixed", "SCOPE_MISMATCH"), ("currency", "CURRENCY_MISMATCH"), ("short", "PERIOD_MISMATCH")):
            expire()
            fixture.mode = mode
            mismatch = post()["comparison"]
            assert mismatch["status"] == "PARTIAL"
            assert all(m["reason"] == reason and m.get("difference") is None and m.get("changePercent") is None for m in mismatch["metrics"]), mismatch
            assert all(m["current"]["sourceUrl"] and m["previous"]["sourceUrl"] for m in mismatch["metrics"])
        print("재무 API 검증 통과 · 2개 연도 출처와 원 단위 정밀도 · 캐시 · 호출 실패 보존 · 정정 이력 · 연결/별도 · 회계기간과 통화")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--jar", type=Path)
    args = parser.parse_args()
    with TemporaryDirectory(prefix="career-financial-", dir="/tmp") as directory:
        smoke_company.main(Path(directory), jar=args.jar, check_fn=check)
