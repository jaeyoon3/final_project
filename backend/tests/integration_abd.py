"""Exercise B's HTTP API, A's saved filing comparison, and D's real guide runner.

Start the integrated web server and dev/integration-db, then run
python3 tests/integration_abd.py
For a custom server root, export GUIDE_STORAGE_ROOT in both terminals or pass --storage.
Add --fixture to use synthetic filings without a Samsung data import.
Pass --live-key-file <private env file> explicitly for a single GMS run after the stub.
"""
import argparse
import base64
import hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import tempfile
from threading import Thread
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen

BACKEND = Path(__file__).resolve().parents[1]
ORIGIN = 'http://127.0.0.1:18194'
DEFAULT_MODEL = 'gpt-6.1-sol'
ROLE = 'Backend Engineer'
POSTING = 'Design Java and MySQL APIs. Explain your experience with retries and automated tests.'
FILENAME = 'synthetic-portfolio.pdf'
QUOTE = 'Built a Java order API with MySQL and idempotency keys.'


def default_storage():
    # The launcher starts Spring in backend, including when the configured path is relative.
    folder = os.environ.get('GUIDE_STORAGE_ROOT', os.environ.get('DOCUMENT_STORAGE_DIR', 'local-data/documents'))
    return BACKEND / folder


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def fixture_pdf():
    lines = ['Synthetic integration portfolio', QUOTE,
             'Tested repeated requests. Removed duplicate order creation on retries.',
             'Wrote 24 integration tests for order persistence and error handling.']
    stream = ('BT /F1 11 Tf 50 760 Td 18 TL ' + ' T* '.join(f'({s}) Tj' for s in lines) + ' ET').encode()
    objects = [b'<< /Type /Catalog /Pages 2 0 R >>', b'<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
               b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
               b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
               f'<< /Length {len(stream)} >>\nstream\n'.encode() + stream + b'\nendstream']
    data = bytearray(b'%PDF-1.4\n')
    offsets = [0]
    for index, obj in enumerate(objects, 1):
        offsets.append(len(data))
        data.extend(f'{index} 0 obj\n'.encode() + obj + b'\nendobj\n')
    xref = len(data)
    data.extend(f'xref\n0 {len(offsets)}\n0000000000 65535 f \n'.encode())
    for offset in offsets[1:]:
        data.extend(f'{offset:010d} 00000 n \n'.encode())
    data.extend(f'trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n'.encode())
    return bytes(data)


def api(path, *, token=None, body=None, expect=200, media='application/json', origin=ORIGIN, timeout=25):
    headers = {'Content-Type': media}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    payload = json.dumps(body).encode() if isinstance(body, dict) else body
    request = Request(origin + path, data=payload, headers=headers)
    try:
        with urlopen(request, timeout=timeout) as response:
            status, data = response.status, response.read()
    except HTTPError as exc:
        status, data = exc.code, b''
    check(status == expect, f'{request.method if hasattr(request, "method") else request.get_method()} {path} -> {status}, expected {expect}')
    return json.loads(data) if data else None


def sql(query):
    run = subprocess.run([str(BACKEND / 'dev/integration-db'), 'sql'], input=query + '\n',
                         text=True, capture_output=True, cwd=BACKEND, check=True)
    return run.stdout.strip()


def env_file(path):
    result = {}
    for line in path.read_text().splitlines():
        line = line.strip().removeprefix('export ')
        if line and not line.startswith('#') and '=' in line:
            key, value = line.split('=', 1)
            result[key.strip()] = value.strip().strip("'\"")
    return result


def new_account(http=api):
    email = f'abd-{secrets.token_hex(8)}@example.test'
    password = 'Synth-A9!' + secrets.token_hex(12)
    http('/api/auth/signup', body=dict(email=email, password=password, name='E2E'), expect=201)
    token = http('/api/auth/login', body=dict(email=email, password=password))['accessToken']
    return token, int(http('/api/users/me', token=token)['userId'])


def create_input(storage, fixture, http=api):
    pdf = fixture_pdf()
    token, user = new_account(http)
    marker = secrets.token_hex(24)
    multipart = (f'--{marker}\r\nContent-Disposition: form-data; name="file"; filename="{FILENAME}"\r\n'
                 'Content-Type: application/pdf\r\n\r\n').encode() + pdf + f'\r\n--{marker}--\r\n'.encode()
    doc = http('/api/documents', body=multipart, token=token, expect=201, media='multipart/form-data; boundary=' + marker)
    doc_id = int(doc['documentId'])
    path = f'/api/documents/{doc_id}'
    check(http(path, token=token) == doc, 'Owner PDF metadata mismatch')
    http(path, expect=401)
    second_token, _ = new_account(http)
    http(path, token=second_token, expect=404)
    stored = json.loads(sql(f"SELECT JSON_OBJECT('owner', user_id, 'name', file_name, 'path', file_path) FROM documents WHERE document_id={doc_id};"))
    check(stored['owner'] == user and stored['name'] == FILENAME, 'Document ownership or name mismatch')
    relative_name = stored['path']
    check(bool(relative_name) and Path(relative_name).name == relative_name, 'Expected a storage-relative filename')
    local_file = (storage / relative_name).resolve()
    check(local_file.is_relative_to(storage) and local_file.read_bytes() == pdf, 'Stored B bytes mismatch')

    if fixture:
        name = sql(Path(__file__).with_name('integration_abd_company.sql').read_text(encoding='utf-8'))
        field, expected = 'name', name
    else:
        name, field, expected = '삼성전자', 'corpCode', '00126380'
    companies = http('/api/v1/companies?keyword=' + quote(name))
    match = next((item for item in companies['items'] if item[field] == expected), None)
    check(match is not None, 'Company missing. Use --fixture or import the Samsung sample.')
    company_id = int(match['companyId'])
    company = f'/api/v1/companies/{company_id}'
    http(company)
    report = json.loads(sql(f"""
        SELECT JSON_OBJECT('comparisonId', c.comparison_id, 'sourceId', s.source_id, 'previousSourceId', c.previous_source_id,
               'summary', s.summary, 'change_summary', s.change_summary, 'receipt', s.external_key, 'sourceUrl', s.source_url)
        FROM company_disclosure_comparisons c JOIN company_sources s ON s.company_id=c.company_id AND s.source_id=c.current_source_id
        WHERE c.company_id={company_id} AND c.owner_token IS NULL AND c.result_json IS NOT NULL
        ORDER BY s.published_at DESC, s.external_key DESC, c.comparison_id DESC LIMIT 1;
    """))
    check(report['summary'] and report['change_summary'] and report['previousSourceId'], 'Missing published report or comparison')
    comparison = http(f"{company}/disclosure-comparisons/{int(report['comparisonId'])}")
    check(comparison['current']['sourceId'] == report['sourceId'] and comparison['current']['summary'] == report['summary']
          and comparison['previous']['sourceId'] == report['previousSourceId']
          and '\n'.join(x['description'] for x in comparison['issues']) == report['change_summary'],
          'A HTTP result does not match MySQL report')

    application = secrets.randbelow(1 << 44) + 1
    # Branch C has no application endpoint in this integration.
    sql(f"""START TRANSACTION;
        INSERT INTO applications (application_id,user_id,company_id,job_title,posting_text)
        VALUES ({application},{user},{company_id},'{ROLE}','{POSTING}');
        INSERT INTO application_documents (application_id,document_id) VALUES ({application},{doc_id});
        COMMIT;""")
    payload = {'application_id': application, 'target_role': ROLE, 'posting_text': POSTING,
               'user_document': {'document_id': doc_id, 'file_name': FILENAME, 'file_ref': 'F1', 'local_file_path': str(local_file)},
               'company_report': {k: report[k] for k in ['summary', 'change_summary']}}
    evidence = dict(companyName=name, companyDataSource='synthetic SQL fixture' if fixture else 'saved OpenDART filings',
                    userId=user, documentId=doc_id, companyId=company_id, applicationId=application,
                    comparisonId=report['comparisonId'], sourceId=report['sourceId'], previousSourceId=report['previousSourceId'],
                    receipt=report['receipt'], sourceUrl=report['sourceUrl'], disclosureIssueCount=len(comparison['issues']),
                    uploadStatus=201, storedRelativeFilename=relative_name, storedBytesMatchUpload=True,
                    pdfSha256=hashlib.sha256(pdf).hexdigest(), anonymousDocumentStatus=401, otherOwnerDocumentStatus=404,
                    applicationCreation='C SQL fixture', guideCreation='D GuideDemoRunner')
    return payload, pdf, evidence, token, second_token


def model_reply(report):
    phrase = report["summary"].strip().splitlines()[0][:55].strip()
    return {'schemaVersion':'guide-result-v5',
            'companyIssues':[dict(id='I1', sourcePhrase=phrase, title='Published report comparison', summary='Review the changes in the supplied filings.',
                                  roleRelevance='Consider how reliable systems can support this work.', companyCitationIds=['C1_SUMMARY', 'C1_CHANGE_SUMMARY'])],
            'recommendedExperiences':[dict(id='E1', title='Reliable order API', reason='Relate the portfolio project to the posting.',
                                          companyIssueIds=['I1'], documentCitationIds=['D1'], postingCitationIds=['P1'])],
            'interviewQuestions':[dict(id='Q1', experienceRef='E1', companyIssueRef='I1', question=f'Given {phrase}, how would you adapt duplicate order checks?',
                                       answerGuide='Compare the retry paths against existing order records.',
                                       intent='Explain idempotency and test coverage.', answerCitationIds=['D1'])],
            'writingSuggestions':[], 'documentEvidence':[dict(id='D1', fileRef='F1', page=1, quote=QUOTE)], 'warnings':[]}


def stub_server(payload, pdf):
    class Stub(BaseHTTPRequestHandler):
        calls = 0
        problem = None

        def log_message(self, *_):
            pass

        def do_POST(self):
            Stub.calls += 1
            try:
                check(self.path == '/v1/responses' and self.headers['Authorization'] == 'Bearer fixture-only', 'Mock route or credential mismatch')
                body = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
                check(body.get('model') == DEFAULT_MODEL, 'Unexpected default model for the guide request')
                content = [part for msg in body['input'] for part in msg.get('content', [])]
                attachment, = [p for p in content if p.get('type') == 'input_file']
                check(attachment['filename'] == FILENAME and base64.b64decode(attachment['file_data'].split(',', 1)[1]) == pdf, 'Provider did not receive the original PDF')
                context, = [json.loads(p['text']) for p in content if p.get('type') == 'input_text' and p['text'].lstrip().startswith('{') and 'guide-input-v4' in p['text']]
                check(context['company_report'] == payload['company_report'] and context['posting_text'] == POSTING
                      and context['target_role'] == ROLE and context['user_document']['page_count'] == 1, 'Provider context mismatch')
                check('local_file_path' not in context['user_document'] and body['text']['format']['type'] == 'json_schema', 'Provider document metadata or schema mismatch')
                item = dict(id='msg_abd', type='message', role='assistant', status='completed',
                            content=[dict(type='output_text', text=json.dumps(model_reply(payload['company_report'])), annotations=[])])
                result = dict(id='resp_abd_fixture', object='response', created_at=1, status='completed', model=body['model'],
                              output=[item], usage=dict(input_tokens=100, output_tokens=50, total_tokens=150))
                data = json.dumps(result).encode()
                self.send_response(200)
                self.send_header('Content-Type', 'application/json')
                self.send_header('Content-Length', str(len(data)))
                self.end_headers()
                self.wfile.write(data)
            except Exception as exc:
                Stub.problem = type(exc).__name__ + ': ' + str(exc)
                self.send_error(422)
    server = HTTPServer(('127.0.0.1', 0), Stub)
    Thread(target=server.serve_forever, daemon=True).start()
    return server, Stub


def run_d(jar, storage, run_dir, payload, evidence, key, model, *, stub=None):
    mode = 'mock' if stub else 'live'
    input_file, output_file = run_dir / 'input.json', run_dir / f'{mode}-output.json'
    input_file.write_text(json.dumps(payload, ensure_ascii=False))
    db = env_file(BACKEND / '.local/mysql/app.env')
    check('127.0.0.1:33318/career_integration' in db['DB_URL'], 'Unexpected database target')
    private_runtime = BACKEND / '.local/verification/runtime.env'
    runtime = env_file(private_runtime) if private_runtime.is_file() else {}
    proc_env = {**os.environ, **runtime, **db, 'DB_USERNAME': db['DB_USER'], 'GMS_KEY': key, 'GMS_MODEL': model,
                'GUIDE_INPUT': str(input_file), 'GUIDE_OUTPUT': str(output_file),
                'GUIDE_STORAGE_ROOT': str(storage)}
    java = Path(os.environ['JAVA_HOME']) / 'bin/java' if os.environ.get('JAVA_HOME') else 'java'
    cmd = [str(java), '-jar', str(jar), '--spring.profiles.active=gms,mysql,gms-guide-demo',
           '--spring.main.web-application-type=none', '--integration.guide.linked-document=true']
    if stub:
        cmd.append(f'--spring.ai.openai.base-url=http://127.0.0.1:{stub.server_port}/v1')
    with (run_dir / f'{mode}.log').open('w') as log:
        run = subprocess.run(cmd, cwd=BACKEND, env=proc_env, stdout=log, stderr=subprocess.STDOUT, timeout=110)
    if run.returncode or not output_file.is_file():
        log_text = (run_dir / f'{mode}.log').read_text()
        codes = sorted(set(re.findall(r'ERR_[A-Z_]+', log_text)))
        raise RuntimeError(f'{mode} D runner failed ({run.returncode}, {codes}). Inspect {run_dir}/{mode}.log locally.')
    result = json.loads(output_file.read_text())
    return verify_saved_guide(result, payload, evidence, mode)


def verify_saved_guide(result, payload, evidence, mode):
    guide_id = int(result['guideId'])
    db_result = json.loads(sql(f"SELECT result_json FROM guides WHERE guide_id={guide_id} AND application_id={int(payload['application_id'])};"))
    check({k: v for k, v in result.items() if k != 'guideId'} == db_result, 'MySQL guide JSON differs from returned guide')
    meta = result['generation']
    check(meta['savedToDatabase'] is True and meta['pdfSha256'] == evidence['pdfSha256'] and meta['pdfPageCount'] == 1, 'Stored PDF identity mismatch')
    check(result['applicationId'] == payload['application_id'] and result['companyDataStatus'] == 'AVAILABLE', 'Missing company context')
    citations = [ev for group in ['companyIssues','recommendedExperiences','interviewQuestions'] for item in result[group] for ev in item.get('evidence', [])]
    docs = [ev for ev in citations if ev['type'] == 'DOCUMENT']
    check(docs and all(ev['documentId'] == evidence['documentId'] and ev['page'] == 1 for ev in docs), 'PDF citation not linked to B document')
    company_cited = [ev for ev in citations if ev['type'] == 'COMPANY']
    report = payload['company_report']
    check(company_cited and all(ev['quote'] == report[ev['sourceField']] for ev in company_cited), 'Company citation mismatch')
    return dict(guideId=guide_id, provider=mode, model=meta['modelId'], persistedJsonVerified=True,
                companyEvidence=sorted(set(ev['id'] for ev in company_cited)), experiences=len(result['recommendedExperiences']),
                questions=len(result['interviewQuestions']), pdfEvidencePage=1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fixture', action='store_true', help='Create a separate synthetic company and saved comparison in career_integration')
    parser.add_argument('--storage', type=Path, default=default_storage(), help='PDF directory used by the web server')
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--live-key-file', type=Path)
    parser.add_argument('--live-model', default=DEFAULT_MODEL)
    args = parser.parse_args()
    os.umask(0o077)
    jar = args.jar or next((j for j in (BACKEND / 'build/libs').glob('*.jar') if not j.name.endswith('-plain.jar')), None)
    check(jar and jar.is_file(), 'Build the integration bootJar first')
    check(sql('SELECT DATABASE();') == 'career_integration', 'Unexpected MySQL target')
    root = BACKEND / '.local/abd-runs'
    root.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='journey-', dir=root))
    print(f'Evidence directory: {directory}', flush=True)
    data, pdf, evidence, _, _ = create_input(args.storage.resolve(), args.fixture)
    evidence['guides'] = []
    def record():
        (directory / 'evidence.json').write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + '\n')
    record()
    mock, handler = stub_server(data, pdf)
    try:
        evidence['guides'].append(run_d(jar, args.storage.resolve(), directory, data, evidence, 'fixture-only', DEFAULT_MODEL, stub=mock))
        check(handler.calls == 1, 'Expected one mock provider request')
        evidence['mockProviderRequests'] = handler.calls
        record()
    finally:
        mock.shutdown()
        mock.server_close()
        if handler.problem:
            raise RuntimeError(handler.problem)
    if args.live_key_file:
        keys = env_file(args.live_key_file)
        key = keys.get('GMS_API_KEY') or keys.get('GMS_KEY') or keys.get('AI_API_KEY')
        check(key, 'GMS key missing from supplied private env file')
        evidence['guides'].append(run_d(jar, args.storage.resolve(), directory, data, evidence, key, args.live_model))
        record()
    print(json.dumps(evidence, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
