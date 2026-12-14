"""Run the two read-only local Spring Boot variants used by the HTTP search benchmark."""

import argparse
import base64
from contextlib import ExitStack, contextmanager
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time
from urllib.parse import urlencode, urlsplit
from urllib.request import urlopen
from zipfile import ZipFile


HERE = Path(__file__).resolve().parent
BACKEND = HERE.parents[1]
MAPPER = "mapper/CompanyMapper.xml"
BOOT_CLASSES = "BOOT-INF/classes/"
SEARCH_ID = re.compile(rb'(?m)^    <select id="search" [^>]+>[\s\S]+?^    </select>')
SEARCH_JOIN = "JOIN companies c ON c.company_id = search_page.company_id"


def options():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app-env", type=Path, help="DB_URL, DB_USER and DB_PASSWORD dotenv file")
    parser.add_argument("--jar", type=Path, help="Executable bootJar under backend/build/libs by default")
    java_name = "java.exe" if os.name == "nt" else "java"
    default_java = Path(os.environ["JAVA_HOME"]) / "bin" / java_name if os.environ.get("JAVA_HOME") else shutil.which(java_name)
    parser.add_argument("--java", default=default_java, help="Java 21 executable")
    parser.add_argument("--metadata", type=Path, help="Write hashes, runtime and port numbers as JSON")
    parser.add_argument("--candidate-first", action="store_true", help="Start the candidate JVM before the baseline")
    parser.add_argument("command", nargs=argparse.REMAINDER, help="After --, optional client command with {baseline_port} and {candidate_port}")
    return parser.parse_args()


def app_environment(file):
    # Only pass the DB credentials and OS essentials. Neither Spring profiles nor AI keys are needed.
    env = {k: v for k, v in os.environ.items() if k.upper() in {
        "PATH", "HOME", "USERPROFILE", "SYSTEMROOT", "WINDIR", "TMP", "TEMP", "TMPDIR", "LANG", "TZ"
    } or k.startswith("LC_")}
    db_keys = ("DB_URL", "DB_USER", "DB_PASSWORD")
    if file:
        for line in file.read_text(encoding="utf-8-sig").splitlines():
            key, sep, value = line.partition("=")
            if sep and key.strip() in db_keys:
                value = value.strip()
                if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
                    value = value[1:-1]
                env[key.strip()] = value
    else:
        env.update({k: os.environ[k] for k in db_keys if k in os.environ})
    if any(key not in env for key in db_keys):
        raise ValueError("Supply DB_URL, DB_USER and DB_PASSWORD via the environment or --app-env")
    jdbc_url = env["DB_URL"]
    target = urlsplit(jdbc_url.removeprefix("jdbc:"))
    if (not jdbc_url.startswith("jdbc:mysql://") or target.hostname not in {"127.0.0.1", "localhost", "::1"}
            or target.username is not None or target.password is not None or not target.path.strip("/")):
        raise ValueError("Use a local MySQL JDBC URL pointing to a test schema")
    env["JWT_SECRET_BASE64"] = base64.b64encode(os.urandom(48)).decode()
    env["SPRING_PROFILES_ACTIVE"] = "default"
    return env


def prepare_mappers(jar, temp_root):
    with ZipFile(jar) as archive:
        original = archive.read(BOOT_CLASSES + MAPPER)
        other_resources = sorted(
            "classpath:/" + name[len(BOOT_CLASSES):] for name in archive.namelist()
            if re.fullmatch(BOOT_CLASSES + r"mappers?/[^/]+\.xml", name) and name != BOOT_CLASSES + MAPPER
        )
    source = BACKEND / "src/main/resources" / MAPPER
    if original != source.read_bytes():
        raise ValueError("The packaged mapper differs from the working copy. Run the Gradle bootJar task first.")
    alternative = (HERE / "search-candidate.xml").read_bytes().strip(b"\r\n").replace(b"\r\n", b"\n")
    if b"\r\n" in original:
        alternative = alternative.replace(b"\n", b"\r\n")
    candidate, replacements = SEARCH_ID.subn(lambda _: alternative, original)
    if replacements != 1 or candidate == original:
        raise ValueError("Expected exactly one original search statement to replace")
    resources, hashes = {}, {}
    for label, data in [("baseline", original), ("candidate", candidate)]:
        file = temp_root / (label + ".xml")
        file.write_bytes(data)
        resources[label] = ",".join([file.as_uri(), *other_resources])
        hashes[label] = hashlib.sha256(data).hexdigest()
    return resources, hashes


@contextmanager
def start_server(java, jar, env, root, label, locations, preflight):
    suffix = "probe" if preflight else "measure"
    app_dir = root / (label + "-" + suffix)
    app_dir.mkdir()
    log_file = app_dir / "server.log"
    args = [str(java), "-Xms256m", "-Xmx512m", "-jar", str(jar),
            "--server.address=127.0.0.1", "--server.port=0",
            "--spring.datasource.hikari.read-only=true",
            "--spring.datasource.hikari.connection-init-sql=SET SESSION TRANSACTION READ ONLY",
            "--spring.sql.init.mode=never", "--mybatis.mapper-locations=" + locations]
    if preflight:
        args.append("--logging.level.com.ssafy.enterprise.company.CompanyMapper.search=DEBUG")
    with log_file.open("wb") as log:
        app = subprocess.Popen(args, env=env, cwd=app_dir, stdout=log, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 75
            while time.monotonic() < deadline:
                if app.poll() is not None:
                    raise RuntimeError(f"{label} server exited with code {app.returncode}. Check Java and DB settings.")
                content = log_file.read_text(encoding="utf-8", errors="replace")
                match = re.search(r"Tomcat started on port (\d+)", content)
                if match:
                    port = int(match.group(1))
                    break
                time.sleep(.25)
            else:
                raise TimeoutError(f"Timed out waiting for the {label} Spring Boot server")
            yield port, log_file
        finally:
            if app.poll() is None:
                app.terminate()
                try:
                    app.wait(10)
                except subprocess.TimeoutExpired:
                    app.kill()
                    app.wait()


def probe(port):
    query = urlencode({"keyword": "삼성전자", "size": 10})
    with urlopen(f"http://127.0.0.1:{port}/api/v1/companies?{query}", timeout=20) as response:
        return json.load(response)


def sha256_file(file):
    digest = hashlib.sha256()
    with file.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main():
    args = options()
    jars = [p for p in (BACKEND / "build/libs").glob("*.jar") if not p.name.endswith("-plain.jar")]
    if not args.jar and len(jars) != 1:
        raise ValueError("Build the Spring Boot executable JAR or specify --jar")
    jar = (args.jar or jars[0]).resolve()
    java_version = subprocess.check_output([str(args.java), "-version"], stderr=subprocess.STDOUT, text=True).splitlines()[0]
    if not re.search(r'version "21[."]', java_version):
        raise ValueError("Select the team's Java 21 with --java or JAVA_HOME")
    env = app_environment(args.app_env)
    with tempfile.TemporaryDirectory(prefix="career-http-search-") as tmp:
        root = Path(tmp).resolve()
        resources, hashes = prepare_mappers(jar, root)
        start_order = ["candidate", "baseline"] if args.candidate_first else ["baseline", "candidate"]
        verified_sql = {}
        results = []
        for label in start_order:
            with start_server(args.java, jar, env, root, label, resources[label], True) as (port, log):
                results.append(probe(port))
                content = log.read_text(encoding="utf-8", errors="replace")
                match = re.search(r"Preparing: (SELECT c\.company_id AS companyId[^\n]+)", content)
                if not match or ((SEARCH_JOIN in match.group(1)) != (label == "candidate")):
                    raise RuntimeError(f"MyBatis did not execute the intended {label} search SQL")
                verified_sql[label] = match.group(1).strip()
        if results[0] != results[1]:
            raise RuntimeError("Spring Boot SQL probe returned different search results")
        with ExitStack() as servers:
            ports = {}
            for label in start_order:
                port, _ = servers.enter_context(start_server(args.java, jar, env, root, label, resources[label], False))
                ports[label] = port
                if probe(port) != results[0]:
                    raise RuntimeError(f"{label} search response changed after SQL verification")
            metadata = {"java": java_version, "jvm_heap": "-Xms256m -Xmx512m", "jar_file": jar.name,
                        "jar_sha256": sha256_file(jar), "mapper_sha256": hashes,
                        "verified_sql": verified_sql, "ports": ports, "jvm_start_order": start_order}
            if args.metadata:
                args.metadata.write_text(json.dumps(metadata, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
            print(json.dumps(metadata, indent=2, ensure_ascii=False), flush=True)
            command = args.command
            if command[:1] == ["--"]:
                command = command[1:]
            if command:
                tokens = {label + "_port": str(port) for label, port in ports.items()}
                subprocess.run([token.replace("{baseline_port}", tokens["baseline_port"])
                                .replace("{candidate_port}", tokens["candidate_port"]) for token in command], check=True)
            else:
                input("Servers ready. Press Enter after the benchmark to stop both.\n")


if __name__ == "__main__":
    main()
