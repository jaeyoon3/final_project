"""Check two company search APIs against each other and the same local MySQL dataset."""
import argparse
from contextlib import ExitStack
import json
import os
from pathlib import Path
import subprocess
import tempfile
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import urlopen

from performance.run_search_servers import SEARCH_JOIN, app_environment, prepare_mappers, start_server

TYPE_SQL = {
    "DISCLOSURE": "company_id IN (SELECT company_id FROM company_sources WHERE source_type='DART_REPORT')",
    "PROFILE": """(COALESCE(address,'') <> '' OR COALESCE(homepage,'') <> '' OR COALESCE(industry_code,'') <> ''
        OR company_id IN (SELECT company_id FROM company_sources WHERE source_type IN ('FSC_PROFILE','DART_PROFILE')))""",
    "NEWS": "company_id IN (SELECT company_id FROM news_article WHERE company_id IS NOT NULL)",
}


def sql_literal(text):
    return f"CONVERT(X'{text.encode('utf-8').hex()}' USING utf8mb4)"


def get(port, params):
    try:
        response = urlopen(f"http://127.0.0.1:{port}/api/v1/companies?" + urlencode(params), timeout=10)
    except HTTPError as error:
        response = error
    with response:
        return response.status, json.load(response)


def verify(args):
    env = app_environment(args.app_env)
    url = urlsplit(env["DB_URL"].removeprefix("jdbc:"))

    def sql(query):
        result = subprocess.run(
            ["mysql", "--no-defaults", "--no-login-paths", "--protocol=tcp", "--host", url.hostname,
             "--port", str(url.port or 3306), "--user", env["DB_USER"], "--database", url.path.strip("/"),
             "--default-character-set=utf8mb4", "--batch", "--skip-column-names"],
            input=f"START TRANSACTION READ ONLY;\n{query};\nROLLBACK;\n", capture_output=True, encoding="utf-8",
            env={**os.environ, "MYSQL_PWD": env["DB_PASSWORD"]}, check=True)
        return result.stdout.splitlines()

    term = args.tie_name
    literal = sql_literal(term)
    name_filter = f"INSTR(name,{literal}) > 0"
    equal_ids = [int(s) for s in sql(f"SELECT company_id FROM companies WHERE name={literal} ORDER BY company_id")]
    if len(equal_ids) < 2:
        raise ValueError("Choose --tie-name with at least two matching company IDs in the test DB.")
    start = int(sql(f"SELECT COUNT(*) FROM companies WHERE {name_filter} AND name < {literal}")[0])
    count = int(sql(f"SELECT COUNT(*) FROM companies WHERE {name_filter}")[0])
    last = (count - 1) // 2
    cases = {
        "default": {},
        "blank": {"keyword": "  "},
        "trimmed": {"keyword": f" {term} "},
        "tie_left": {"keyword": term, "size": 1, "page": start},
        "tie_right": {"keyword": term, "size": 1, "page": start + 1},
        "last": {"keyword": term, "size": 2, "page": last},
        "past_last": {"keyword": term, "size": 2, "page": last + 1},
        "max_page": {"page": 2147483647, "size": 100},
        "percent_literal": {"keyword": "%"}, "underscore_literal": {"keyword": "_"},
        "200_codepoints": {"keyword": "🙂" * 200},
        "region": {"region": "11"}, "profile": {"infoType": "PROFILE"},
        "report": {"infoType": "DISCLOSURE"}, "news": {"infoType": "NEWS"},
        "region_news": {"region": "26", "infoType": "NEWS"},
        "region_report": {"region": "11", "infoType": "DISCLOSURE"},
        "all_filters": {"keyword": term, "region": "11", "infoType": "DISCLOSURE"},
    }
    invalid = {
        "negative_page": ("page", -1),
        "nonnumeric_page": ("page", "abc"),
        "overflow_page": ("page", 2147483648),
        "size_zero": ("size", 0),
        "size_large": ("size", 101),
        "201_codepoints": ("keyword", "🙂" * 201),
        "bad_region": ("region", "99"),
        "bad_type": ("infoType", "news"),
    }
    results = {}
    cases.update({key: {field: value} for key, (field, value) in invalid.items()})
    for name, params in cases.items():
        baseline = get(args.baseline_port, params)
        candidate = get(args.candidate_port, params)
        if baseline != candidate:
            raise ValueError(f"{name}: status or complete JSON differs between variants")
        status, body = baseline
        if name in invalid:
            error_field = invalid[name][0]
            if (status, body["code"], body["field"], body["retryable"]) != (400, "ERR_INVALID_INPUT", error_field, False):
                raise ValueError(f"{name}: error contract mismatch")
            results[name] = {"http": status, "field": error_field}
            continue
        if status != 200:
            raise ValueError(f"{name}: expected HTTP 200, got {status}")
        conditions = []
        if keyword := params.get("keyword", "").strip():
            conditions.append(f"INSTR(name, {sql_literal(keyword)}) > 0")
        if region := params.get("region"):
            conditions.append("region_code=" + sql_literal(region))
        if kind := params.get("infoType"):
            conditions.append(TYPE_SQL[kind])
        scope = "FROM companies" + (" WHERE " + " AND ".join(conditions) if conditions else "")
        page, size = params.get("page", 0), params.get("size", 20)
        database = sql(f"SELECT COUNT(*) {scope}; SELECT company_id {scope} "
                       f"ORDER BY name, company_id LIMIT {size} OFFSET {page * size}")
        total, expected = int(database[0]), [int(value) for value in database[1:]]
        ids = [item["companyId"] for item in body["items"]]
        if (body["page"], body["size"], body["totalElements"], ids) != (page, size, total, expected):
            raise ValueError(f"{name}: page metadata or ordered IDs differ from MySQL")
        results[name] = {"http": status, "total": total, "returned": len(ids)}
        if name in ("tie_left", "tie_right"):
            index = 0 if name == "tie_left" else 1
            if ids != [equal_ids[index]] or body["items"][0]["name"] != term:
                raise ValueError(f"{name}: unexpected same-name row")
            results[name]["id"] = ids[0]
    if args.fixture:
        for name, expected in {"region": 2, "report": 2, "news": 1, "profile": 2,
                               "region_news": 1, "all_filters": 1, "percent_literal": 1, "underscore_literal": 1}.items():
            if results[name]["total"] != expected:
                raise ValueError(f"{name}: missing fixture coverage")
    report = {"dataset": "synthetic" if args.fixture else "directory", "companies": results["default"]["total"],
              "same_name": term, "same_name_count": len(equal_ids),
              "comparisons": len(results), "status_and_full_json_equal": True,
              "all_success_pages_match_mysql_total_and_ordered_ids": True, "cases": results}
    print(f"{report['dataset']}: {len(results)} response pairs passed; {report['companies']} companies")
    return report


def isolated_fixture(output):
    from smoke_company import main as disposable_mysql

    def run(work, sql, java, env, _):
        sql("""INSERT INTO companies(company_id,name,address,homepage,region_code) VALUES
            (73,'가상산업',NULL,'https://example.invalid','11'), (71,'가상산업',NULL,NULL,'11'),
            (72,'가상산업',NULL,NULL,'26'), (70,'가상%_연구소',NULL,NULL,NULL);
            INSERT INTO company_sources(company_id,source_type,external_key) VALUES
            (71,'DART_REPORT','doc-1'),(71,'DART_REPORT','doc-2'),(71,'FSC_PROFILE','profile-1'),
            (72,'DART_REPORT','doc-3');
            INSERT INTO news_article(source_key,source_url,title,fetched_at,company_id) VALUES
            ('n1','https://example.invalid/1','시험1',NOW(),72),('n2','https://example.invalid/2','시험2',NOW(),72);""")
        env_file = work / "fixture.env"
        env_file.touch(mode=0o600)
        env_file.write_text("".join(f"{k}={env[k]}\n" for k in ("DB_URL", "DB_USER", "DB_PASSWORD")), encoding="utf-8")
        jar = Path(java[-1])
        maps, _ = prepare_mappers(jar, work)
        config = app_environment(env_file)
        with ExitStack() as servers:
            ports = {}
            for variant, locations in maps.items():
                port, sql_log = servers.enter_context(start_server(java[0], jar, config, work, variant, locations, True))
                ports[variant] = port
                if variant == "candidate":
                    candidate_log = sql_log
            args = argparse.Namespace(app_env=env_file, baseline_port=ports["baseline"],
                                      candidate_port=ports["candidate"], tie_name="가상산업", fixture=True)
            report = verify(args)
            if SEARCH_JOIN not in candidate_log.read_text(encoding="utf-8"):
                raise RuntimeError("Fixture did not execute the candidate search SQL.")

            def read_page(page):
                params = {"keyword": "가상산업", "size": 1, "page": page}
                responses = [get(ports[variant], params) for variant in ("baseline", "candidate")]
                if responses[0] != responses[1] or responses[0][0] != 200:
                    raise ValueError("Page changed differently between the two search variants.")
                body = responses[0][1]
                return {"page": body["page"], "ids": [row["companyId"] for row in body["items"]],
                        "total": body["totalElements"]}

            first = read_page(0)
            # Only this disposable MySQL fixture accepts writes. The API sessions remain read-only.
            sql("INSERT INTO companies(name) VALUES ('0가상산업')")
            second = read_page(1)
            order = sql("SELECT company_id FROM companies WHERE INSTR(name,'가상산업')>0 "
                        "ORDER BY name,company_id").stdout.splitlines()
            if (first, second, order) != ({"page": 0, "ids": [71], "total": 3},
                                          {"page": 1, "ids": [71], "total": 4}, ["74", "71", "72", "73"]):
                raise ValueError("Expected insertion before the offset boundary to repeat company 71.")
            report["offset_during_insert"] = {
                "scope": "Additional experiment on the disposable fixture only, after all fixed-dataset cases",
                "http_requests": 4, "variants": ["baseline", "candidate"], "keyword": "가상산업", "size": 1,
                "first_page_before_insert": first, "inserted_name": "0가상산업", "inserted_company_id": 74,
                "db_order_after_insert": [int(value) for value in order], "second_page_after_insert": second,
                "same_company_seen_twice": True, "complete_responses_equal_between_variants": True,
            }
            output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            print("Offset observation: both variants repeated ID 71 on page 1 after insertion (4 HTTP requests).")
    with tempfile.TemporaryDirectory(prefix="search-contract-") as temp:
        disposable_mysql(Path(temp), check_fn=run)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-port", type=int)
    parser.add_argument("--candidate-port", type=int)
    parser.add_argument("--app-env", type=Path)
    parser.add_argument("--tie-name", default="대원산업")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--isolated-fixture", action="store_true", help="Run the two variants on a disposable, populated MySQL instance")
    parser.set_defaults(fixture=False)
    args = parser.parse_args()
    if args.isolated_fixture:
        isolated_fixture(args.out)
    elif args.baseline_port and args.candidate_port:
        args.out.write_text(json.dumps(verify(args), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    else:
        parser.error("Supply both local server ports, or use --isolated-fixture.")
