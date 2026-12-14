"""Verify one guide POST, two authenticated GETs and the stored MySQL snapshot.

Run with the local guide-api server on --port, using its document storage.
This submits one generation request to the provider configured on that server.
"""
import argparse
from functools import partial
import hashlib
import json
import os
from pathlib import Path
import tempfile

from integration_abd import BACKEND, api, check, create_input, default_storage, sql, verify_saved_guide


def write_json(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port', type=int, default=18195)
    parser.add_argument('--storage', type=Path, default=default_storage(), help='PDF directory used by the web server')
    parser.add_argument('--other-storage', type=Path, help='Second directory that must not receive this uploaded PDF')
    parser.add_argument('--fixture', action='store_true', help='Use separate synthetic company filings')
    args = parser.parse_args()
    os.umask(0o077)
    check(1 <= args.port <= 65535, 'Invalid local server port')
    check(sql('SELECT DATABASE();') == 'career_integration', 'Unexpected MySQL target')
    http = partial(api, origin=f'http://127.0.0.1:{args.port}')
    spec = http('/v3/api-docs')['paths']
    check('post' in spec.get('/api/v1/applications/{application_id}/guides', {})
          and 'get' in spec.get('/api/v1/guides/{guide_id}', {}), 'Guide HTTP API unavailable')

    storage = args.storage.resolve()
    other_storage = args.other_storage.resolve() if args.other_storage else None
    check(other_storage != storage, 'The two storage roots must be different')
    payload, _, evidence, token, second_token = create_input(storage, args.fixture, http)
    # The server resolves the original file from the owned document link.
    payload['user_document'] = {'document_id': evidence['documentId'], 'file_ref': 'F1'}
    application = int(evidence['applicationId'])
    count_query = f'SELECT COUNT(*) FROM guides WHERE application_id={application};'
    check(sql(count_query) == '0', 'New application already has a guide')

    root = BACKEND / '.local/abd-runs'
    root.mkdir(parents=True, exist_ok=True)
    directory = Path(tempfile.mkdtemp(prefix='http-', dir=root))
    print(f'Evidence directory: {directory}', flush=True)
    write_json(directory / 'request.json', payload)

    post = f'/api/v1/applications/{application}/guides'
    created = http(post, token=token, body=payload, expect=201, timeout=100)
    write_json(directory / 'created.json', created)
    guide_id = int(created['guideId'])
    get = f'/api/v1/guides/{guide_id}'
    retrieved = http(get, token=token)
    write_json(directory / 'retrieved.json', retrieved)
    repeated = http(get, token=token)
    check(created == retrieved == repeated, 'POST and two GET response objects differ')
    saved = verify_saved_guide(created, payload, evidence, 'server-configured')
    http(get, expect=401)
    http(get, token=second_token, expect=404)
    check(sql(count_query) == '1', 'Unexpected number of saved guides after retrieval')

    if other_storage is not None:
        check(not os.path.lexists(other_storage / evidence['storedRelativeFilename']),
              'Uploaded PDF also exists in the other storage root')
        evidence['absentFromOtherStorage'] = True

    canonical = json.dumps(created, sort_keys=True, separators=(',', ':'), ensure_ascii=False)
    evidence.update(
        guideCreation='HTTP POST', createPath=post, getPath=get, guide=saved,
        createStatus=201, getStatus=200, repeatGetStatus=200, anonymousGuideStatus=401,
        otherOwnerGuideStatus=404, responseJsonEqual=True, canonicalResponseSha256=hashlib.sha256(
            canonical.encode('utf-8')).hexdigest(), savedRowsForApplication=1,
        guideCompanyIssues=len(created['companyIssues']), generatedAt=created['generatedAt'])
    write_json(directory / 'evidence.json', evidence)
    print(json.dumps(evidence, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
