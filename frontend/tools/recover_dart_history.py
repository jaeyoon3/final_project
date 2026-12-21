"""Restore a range of past public DART lists to a development archive.

Usage: python tools/recover_dart_history.py START END [priority dates...]
Dates are ISO dates, inclusive. Needs Python 3.10+, requests and beautifulsoup4.
One sequential reader, no API keys. Existing pages support interrupted runs.
"""
import json
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
import re
import sys
import time
import requests
from save_dart_day import collect, require

ROOT = Path(__file__).resolve().parents[1] / '.local' / 'history'
BASE = 'https://dart.fss.or.kr/dsac001/mainAll.do'
last_call = 0.0


def write_file(path, data):
    temp = path.with_suffix('.tmp')
    temp.write_text(json.dumps(data, ensure_ascii=False, separators=(',', ':')), 'utf8')
    temp.replace(path)


def retrieve(session, day, index, spool):
    global last_call
    path = spool / f'{day}-{index}.html'
    if not path.exists():
        time.sleep(max(0.0, 0.8 - (time.monotonic() - last_call)))
        last_call = time.monotonic()
        r = session.get(BASE, params={'selectDate': day.replace('-', '.'), 'currentPage': index},
                        allow_redirects=False, timeout=(6, 16))
        r.raise_for_status()
        require(r.status_code == 200 and b'id="selectDate"' in r.content, 'Unexpected response')
        temp = path.with_suffix('.tmp')
        temp.write_bytes(r.content)
        temp.replace(path)
    return path


def fetch(session, day, spool):
    paths = [retrieve(session, day, 1, spool)]
    raw = paths[0].read_text('utf8')
    info = re.search(r'class="pageInfo"[^>]*>\s*\[1/([\d,]+)\]', raw)
    if info:
        last = int(info[1].replace(',', ''))
        require(1 <= last <= 500, 'Invalid page count')
        for page in range(2, last + 1):
            paths.append(retrieve(session, day, page, spool))
    data = collect(paths)
    require(data['date'] == day, 'Wrong date')
    return data


def run(start, end, priority):
    require(start <= end < datetime.now(timezone(timedelta(hours=9))).date()
            and (end - start).days < 365, 'Choose up to 365 completed days')
    days = [str(end - timedelta(days=n)) for n in range((end-start).days+1)]
    require(set(priority).issubset(days), 'Priority outside selected dates')
    days = list(dict.fromkeys(priority+days))
    spool = ROOT.parent / 'dart-html'
    for folder in [ROOT, spool]:
        folder.mkdir(parents=True, exist_ok=True)
    index = ROOT / 'index.json'
    manifest = json.loads(index.read_text('utf8')) if index.exists() else {}
    failed = 0
    with requests.Session() as session:
        for day in days:
            path = ROOT / (day + '.json')
            if day in manifest and path.exists():
                continue
            try:
                data = fetch(session, day, spool)
                write_file(path, data)
                manifest[day] = {k:data[k] for k in ['source','date','count','originalCount','checkedAt']}
                write_file(index, manifest)
                print(day, data['originalCount'], '=>', data['count'], 'saved', len(manifest), flush=True)
                failed = 0
            except requests.HTTPError as exc:
                print(day, 'HTTP', exc.response.status_code, flush=True)
                raise
            except Exception as exc:
                print(day, 'SKIP', type(exc).__name__, str(exc)[:100], flush=True)
                # Discard only this day's invalid transient inputs on validation errors.
                if isinstance(exc, (ValueError, AttributeError, TypeError, KeyError)):
                    for item in spool.glob(day + '-*.html'):
                        item.replace(item.with_suffix('.invalid'))
                failed += 1
                if failed >= 2:
                    raise
                time.sleep(3)
    if not set(days).issubset(manifest):
        raise RuntimeError('Not all days were successfully collected')


if __name__ == '__main__':
    run(date.fromisoformat(sys.argv[1]), date.fromisoformat(sys.argv[2]), sys.argv[3:])
