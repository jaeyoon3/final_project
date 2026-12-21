"""Build the JAR first. Tests use a throwaway MySQL instance and a loopback OpenDART fixture."""
import contextlib
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import urlopen
from xml.etree import ElementTree as ET
from zipfile import ZipFile, ZIP_DEFLATED

from refresh_company import DartFixture, check_refresh

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / "build/libs/enterprise-0.0.1-SNAPSHOT.jar"


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


@contextlib.contextmanager
def run_server(command, log, env=None):
    with open(log, "w") as output:
        process = subprocess.Popen(command, stdout=output, stderr=subprocess.STDOUT, env=env)
        try:
            yield process
        finally:
            if process.poll() is None:
                process.terminate()
            process.wait(timeout=30)


def wait_until(check, process, log):
    for _ in range(160):
        if process.poll() is not None:
            raise RuntimeError(log.read_text()[-3000:])
        if check():
            return
        time.sleep(0.25)
    raise RuntimeError("Timed out waiting for isolated service")


def fixture(path, rows):
    xml = ET.Element("result")
    for code, name in rows:
        entry = ET.SubElement(xml, "list")
        ET.SubElement(entry, "corp_code").text = code
        ET.SubElement(entry, "corp_name").text = name
    with ZipFile(path, "w", ZIP_DEFLATED) as archive:
        archive.writestr("CORPCODE.xml", ET.tostring(xml, encoding="utf-8", xml_declaration=True))


def get_json(url):
    try:
        with urlopen(url, timeout=3) as response:
            return response.status, json.load(response)
    except HTTPError as err:
        return err.code, json.load(err)


def check_detail(base_url, sql):
    _, page = get_json(base_url + "?" + urlencode({"keyword": "가상기업"}))
    ids = {item["corpCode"]: item["companyId"] for item in page["items"]}
    company, other = ids["00000101"], ids["00000102"]
    status, empty = get_json(f"{base_url}/{other}")
    assert status == 200 and empty["company"]["companyId"] == other
    assert empty["disclosures"] == [] and empty["analysis"] is None

    # Insert two filings with the same date in reverse receipt order and a source of another type.
    receipt = "20260302000002"
    viewer = f"https://example.invalid/filings/{receipt}"
    original = '<?xml version="1.0" encoding="UTF-8"?>\r\n<DOCUMENT>가상 원문 &amp; 표 ①</DOCUMENT>\r\n'.encode("utf-8")
    sql(f"""
        INSERT INTO company_sources
            (company_id, source_type, source_subtype, external_key, title, published_at, source_url, raw_data, structured_data)
        VALUES ({company}, 'DART_REPORT', 'A001', '{receipt}', '사업보고서', '2026-03-02', '{viewer}',
                X'{original.hex()}', JSON_OBJECT('businessHeading', '사업의 개요', 'businessExcerpt', '공시 발췌')),
               ({company}, 'DART_REPORT', 'A001', '20260302000001', '사업보고서(구판)', '2026-03-02', NULL, NULL, NULL),
               ({company}, 'FSC_PROFILE', NULL, 'profile', '기업 개요', '2026-03-03', NULL, '프로필', NULL);
    """)
    status, detail = get_json(f"{base_url}/{company}")
    assert status == 200 and detail["company"]["companyId"] == company and detail["company"]["corpCode"] == "00000101"
    newest, older, earliest = detail["disclosures"]
    assert [row["rceptNo"] for row in (newest, older, earliest)] == [receipt, "20260302000001", "20250301000001"]
    assert newest["title"] == "사업보고서" and newest["publishedOn"] == "2026-03-02" and newest["sourceUrl"] == viewer
    assert newest["businessHeading"] == "사업의 개요" and newest["businessExcerpt"] == "공시 발췌"
    assert older["originalUrl"] is None
    source = newest["sourceId"]
    original_path = f"/api/v1/companies/{company}/disclosures/{source}/original"
    assert newest["originalUrl"] == original_path and "가상 원문" not in json.dumps(detail, ensure_ascii=False)
    for query, allowed_dispositions in [("", ("attachment",)), ("?download=false", ("inline", None))]:
        with urlopen(f"{base_url}/{company}/disclosures/{source}/original{query}", timeout=3) as response:
            assert response.status == 200 and response.headers.get_content_type() == "text/plain"
            assert response.headers.get_content_disposition() in allowed_dispositions
            assert response.headers["X-Content-Type-Options"] == "nosniff"
            assert response.read() == original

    profile = int(sql("SELECT source_id FROM company_sources WHERE source_type = 'FSC_PROFILE'").stdout)
    for path in ["/999999", f"/{other}/disclosures/{source}/original",
                 f"/{company}/disclosures/{profile}/original", f"/{company}/disclosures/{older['sourceId']}/original",
                 f"/{company}/disclosures/999999/original"]:
        status, error = get_json(base_url + path)
        assert status == 404 and error["code"] == "ERR_NOT_FOUND", (path, status, error)
    for path in ["/0", "/abc", f"/{company}/disclosures/-1/original", f"/{company}/disclosures/abc/original"]:
        status, error = get_json(base_url + path)
        assert status == 400 and error["code"] == "ERR_INVALID_INPUT", (path, status, error)
    older_reports = ", ".join(f"({company}, 'DART_REPORT', 'A001', '20240301{n:06d}', '사업보고서', '2024-03-01')"
                              for n in range(21))
    sql("INSERT INTO company_sources (company_id, source_type, source_subtype, external_key, title, published_at) "
        "VALUES " + older_reports)
    _, latest = get_json(f"{base_url}/{company}")
    receipts = [row["rceptNo"] for row in latest["disclosures"]]
    assert len(receipts) == 20 and receipts == sorted(receipts, reverse=True)
    print("PASS 기업 상세·공시 정렬·본문 발췌, 소속별 원문 조회·UTF-8 바이트 일치, 입력 400·미등록/원문 없음 404", flush=True)


def check(work, sql, java, env, samsung_xml=None):
    def seed(path, success=True, message=None):
        result = subprocess.run(java + ["--spring.main.web-application-type=none", "--company.import-source=file",
                                        "--company.import-file=" + str(path)], env=env, capture_output=True, text=True)
        combined = result.stdout + result.stderr
        assert (result.returncode == 0) == success, combined[-3000:]
        if message:
            assert message in combined, combined[-3000:]

    base_url = "http://127.0.0.1:" + env["SERVER_PORT"] + "/api/v1/companies"

    def get(**params):
        return get_json(base_url + "?" + urlencode(params))

    def web_ready():
        try:
            return get()[0] == 200
        except (OSError, URLError):
            return False

    archive = work / "example.zip"
    fixture(archive, [("00000101", "가상기업"), ("00000102", "가상기업"), ("00000103", "가상%기업")])
    seed(archive, message="입력 3행")
    ids = sql("SELECT corp_code,company_id FROM companies ORDER BY corp_code").stdout
    seed(archive, message="입력 3행")
    fixture(archive, [("00000103", "가상%새이름")])
    seed(archive)
    assert ids == sql("SELECT corp_code,company_id FROM companies ORDER BY corp_code").stdout
    print("PASS 동명 법인·앞자리 0 보존, 재수집과 이름 변경 후 내부 ID 유지", flush=True)

    fixture(archive, [(f"{n:08}", "롤백기업") for n in range(2000, 2500)] + [("invalid", "형식오류")])
    seed(archive, False, "501행")
    assert sql("SELECT COUNT(*) FROM companies").stdout.strip() == "3"
    archive.write_text("<result><status>010</status></result>")
    seed(archive, False, "OpenDART 응답 코드 010")
    print("PASS 501번째 행 오류 시 앞선 500행 롤백, 인증 오류 형식의 모의 XML 판별", flush=True)

    # Only the separate fixture database receives these example source and region fields.
    sql("UPDATE companies SET region_code='11' WHERE corp_code='00000101'; "
        "INSERT INTO company_sources(company_id,source_type,source_subtype,external_key,title,published_at) "
        "SELECT company_id,'DART_REPORT','A001','20250301000001','사업보고서','2025-03-01' "
        "FROM companies WHERE corp_code='00000101'; "
        "UPDATE companies SET address='시험 주소' WHERE corp_code='00000101'; "
        "INSERT INTO news_article(source_key, source_url, title, fetched_at, company_id) "
        "SELECT 'demo', 'https://example.invalid', '가상 기사', NOW(), company_id "
        "FROM companies WHERE corp_code='00000102'")
    dart = DartFixture(samsung_xml)
    with dart.serve() as provider, run_server(java, work / "http.log", {
        **env, "COMPANY_DART_BASE_URL": provider, "OPENDART_API_KEY": "test-only",
        "COMPANY_REFRESH_CACHE_TTL": "PT2S", "COMPANY_REFRESH_MAX_CONCURRENT": "1",
    }) as app:
        wait_until(web_ready, app, work / "http.log")
        status, page = get(keyword="  가상기업  ", size=1, page=1)
        assert status == 200 and page["totalElements"] == 2 and page["page"] == 1
        assert page["items"][0]["corpCode"] == "00000102" and page["items"][0]["homepage"] is None
        assert set(page["items"][0]) == {"companyId", "corpCode", "name", "address", "homepage", "industryCode"}
        assert get(keyword="%")[1]["items"][0]["name"] == "가상%새이름"
        assert get(keyword="미등록")[1]["totalElements"] == 0
        assert get(page=999)[1] == {"items": [], "page": 999, "size": 20, "totalElements": 3}
        assert get(region="11", infoType="DISCLOSURE")[1]["totalElements"] == 1
        assert get(region="26", infoType="DISCLOSURE")[1]["totalElements"] == 0
        assert get(infoType="PROFILE")[1]["items"][0]["corpCode"] == "00000101"
        assert get(infoType="NEWS")[1]["items"][0]["corpCode"] == "00000102"
        for field, value in [("size", "bad"), ("page", -1), ("size", 101), ("region", 99), ("infoType", "BAD")]:
            status, error = get(**{field: value})
            assert status == 400 and error["code"] == "ERR_INVALID_INPUT" and error["field"] == field
        print("PASS HTTP 검색·부분일치·동명 정렬·페이지·빈 결과·지역/자료 필터·잘못된 입력 400", flush=True)
        check_detail(base_url, sql)
        return check_refresh(base_url, sql, dart)


def main(work, jar=None, samsung_xml=None, check_fn=check):
    jar = jar or JAR
    if not jar.exists():
        raise SystemExit("Build first: ./gradlew build")
    server = Path(shutil.which("mysqld")).resolve()
    base = server.parents[1]
    datadir = work / "db"
    sock = work / "mysqld.sock"
    port = free_port()
    http_port = free_port()
    while http_port == port:
        http_port = free_port()
    password = secrets.token_hex(24)
    opts = [str(server), "--no-defaults", f"--basedir={base}", f"--datadir={datadir}"]
    subprocess.run(opts + ["--initialize-insecure"], stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, check=True)
    # The init file runs before connections can be accepted. It holds a test-only random credential.
    init = work / "init.sql"
    init.write_text("ALTER USER 'root'@'localhost' IDENTIFIED BY '" + password + "';\n"
                    "CREATE DATABASE career_check CHARACTER SET utf8mb4;\n"
                    "CREATE USER 'fixture'@'127.0.0.1' IDENTIFIED BY '" + password + "';\n"
                    "GRANT ALL ON career_check.* TO 'fixture'@'127.0.0.1';\n")
    init.chmod(0o600)
    db_cmd = opts + [f"--port={port}", "--bind-address=127.0.0.1", "--skip-name-resolve", "--mysqlx=OFF",
                     "--skip-log-bin", f"--socket={sock}", f"--pid-file={work}/mysql.pid", f"--init-file={init}"]
    # Ignore application/database settings inherited from the caller.
    env = {k: v for k, v in os.environ.items() if not k.startswith(
        ("SPRING_", "MYBATIS_", "DB_", "OPENDART_", "SERVER_", "COMPANY_", "GMS_", "AI_"))}
    env.update(DB_URL=f"jdbc:mysql://127.0.0.1:{port}/career_check", DB_USER="fixture",
               DB_PASSWORD=password, SERVER_PORT=str(http_port))
    java_bin = Path(env["JAVA_HOME"]) / "bin/java" if env.get("JAVA_HOME") else "java"
    javac = Path(env["JAVA_HOME"]) / "bin/javac" if env.get("JAVA_HOME") else "javac"
    subprocess.run([javac, "-d", work, ROOT / "src/main/java/com/ssafy/enterprise/company/DartReportXml.java",
                    ROOT / "src/test/java/com/ssafy/enterprise/company/DartReportXmlRegression.java"], check=True)
    subprocess.run([java_bin, "-cp", work, "com.ssafy.enterprise.company.DartReportXmlRegression"], check=True)
    with run_server(db_cmd, work / "mysql.log") as db:
        def sql(statement, check=True):
            command = [str(base / "bin/mysql"), "--no-defaults", "--protocol=SOCKET", f"--socket={sock}",
                       "--user=root", "--batch", "--skip-column-names", "--default-character-set=utf8mb4", "career_check"]
            return subprocess.run(command, input=statement, env={**env, "MYSQL_PWD": password}, capture_output=True,
                                  text=True, check=check)
        wait_until(lambda: sql("SELECT 1", False).returncode == 0, db, work / "mysql.log")
        for migration in sorted((ROOT / "db").glob("[0-9]*.sql")):
            sql(migration.read_text())
        print("격리 MySQL", sql("SELECT VERSION()").stdout.strip(), flush=True)
        return check_fn(work, sql, [str(java_bin), "-jar", str(jar)], env, samsung_xml)


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="career-company-", dir="/tmp") as directory:
        main(Path(directory))
