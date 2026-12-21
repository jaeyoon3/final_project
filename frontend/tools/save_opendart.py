"""Keep verified snapshots through the local Spring API, without reading any API key.

Usage from frontend: python tools/save_opendart.py http://127.0.0.1:8080 2026-12-21 [dates... | --all]
Default is just the 365-day activity summary. Lists are downloaded sequentially.
"""
from datetime import date, datetime, timedelta, timezone
import json
from pathlib import Path
import re
import sys
import time
from urllib.parse import urlsplit
import requests

OUT = Path(__file__).resolve().parents[1] / '.local' / 'opendart'
SEOUL = timezone(timedelta(hours=9))


def checked(value):
    if not value:
        raise ValueError('Inconsistent response, keeping last complete version')


def publish(path, data):
    tmp = path.with_suffix('.tmp')
    tmp.write_text(json.dumps(data, ensure_ascii=False, separators=(',', ':')), 'utf8')
    tmp.replace(path)


def get(session, root, endpoint, params):
    r = session.get(root + '/api/v1/disclosures/' + endpoint, params=params, timeout=(4, 70),
                    allow_redirects=False)
    r.raise_for_status()
    checked(r.status_code == 200)
    return r.json()


def activity(session, root, end):
    rows = []
    for i in range(0, 365, 28):
        finish = end - timedelta(days=i)
        n = min(28, 365-i)
        data = get(session, root, 'activity', {'end': str(finish), 'days': n})
        checked(datetime.fromisoformat(data['checkedAt']).tzinfo and len(data['days']) == n)
        for j, item in enumerate(data['days']):
            checked(item['date'] == str(finish-timedelta(days=n-1-j)) and
                    type(item['count']) is int and item['count'] >= 0)
            rows.append(dict(date=item['date'], count=item['count'], checkedAt=data['checkedAt']))
    return sorted(rows, key=lambda r: r['date'])


def validate(item, seen):
    no = item['rceptNo']
    checked(re.fullmatch(r'\d{14}', no) and no not in seen and re.fullmatch(r'\d{8}', item['corpCode'])
            and item['companyName'].strip() and item['title'].strip()
            and item['sourceUrl'] == 'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + no)
    seen.add(no)


def save_day(session, root, day):
    rows, seen, total = [], set(), None
    while total is None or len(rows) < total:
        index = len(rows)//10 + 1
        data = get(session, root, 'day', {'date': day, 'page': index})
        if total is None:
            total = data['count']
            checked(type(total) is int and 0 <= total <= 50000)
        checked(data['date'] == day and data['page'] == index and data['count'] == total
                and len(data['filings']) == min(10, total-len(rows)))
        for item in data['filings']:
            validate(item, seen)
            rows.append(item)
    stamp = datetime.now(SEOUL).isoformat()
    result = dict(source='OPENDART_DAY', date=day, count=total, checkedAt=stamp)
    publish(OUT / (day+'.json'), dict(**result, filings=rows))
    return result


def run(root, end, selection):
    checked(urlsplit(root).hostname in ('127.0.0.1','localhost','::1') and
            urlsplit(root).scheme == 'http' and not urlsplit(root).path)
    OUT.mkdir(exist_ok=True, parents=True)
    index = OUT / 'index.json'
    manifest = json.loads(index.read_text('utf8')) if index.exists() else {}
    missed = []
    with requests.Session() as session:
        rows = activity(session, root, end)
        publish(OUT / 'activity.json', dict(source='OPENDART_ACTIVITY', days=rows, end=str(end)))
        print('activity', len(rows), sum(r['count'] for r in rows), flush=True)
        expected = {r['date']: r['count'] for r in rows}
        days = [k for k in selection if k != '--all']
        if '--all' in selection:
            days += [d for d in reversed(expected) if expected[d] and d not in days]
        checked(set(days).issubset(expected))
        failed = 0
        for day in dict.fromkeys(days):
            previous = manifest.get(day, {})
            if day != str(end) and previous.get('count') == expected[day] and (OUT/(day+'.json')).exists():
                continue
            try:
                entry = save_day(session, root, day)
                manifest[day] = entry
                publish(index, manifest)
                print(day, entry['count'], 'expected', expected[day], 'saved', len(manifest), flush=True)
                failed = 0
            except (requests.RequestException, ValueError, KeyError, TypeError) as e:
                print(day, 'skipped', type(e).__name__, flush=True)
                if isinstance(e, requests.HTTPError) and e.response.status_code in (401,403,429,503):
                    raise
                missed.append(day)
                failed += 1
                if failed >= 2:
                    raise
                time.sleep(3)
            time.sleep(.35)
        if missed:
            raise RuntimeError('Missing complete lists for ' + ', '.join(missed))
        # Publish verified full lists as the authoritative count for their own snapshot.
        for row in rows:
            item = manifest.get(row['date'])
            if item and (OUT/(row['date']+'.json')).exists() and datetime.fromisoformat(item['checkedAt']) >= datetime.fromisoformat(row['checkedAt']):
                row.update(count=item['count'], checkedAt=item['checkedAt'])
        publish(OUT / 'activity.json', dict(source='OPENDART_ACTIVITY', days=rows, end=str(end)))


if __name__ == '__main__':
    run(sys.argv[1].rstrip('/'), date.fromisoformat(sys.argv[2]), sys.argv[3:])
