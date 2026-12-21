"""Save a complete set of downloaded DART recent-disclosure pages for local display.

Run from frontend/ with Python 3.10+ and beautifulsoup4.
Use only public daily list HTML, in page order. This does not alter OpenDART counts.
"""
from datetime import datetime, timezone, timedelta
from pathlib import Path
import json
import re
import sys
from bs4 import BeautifulSoup

# The public website does not carry OpenDART D/I004 in the list.
# These are title exclusions only. Never merge these totals with the API series.
OWNERSHIP = re.compile(
    r'최대주주등(?:의주식보유변동|소유주식변동신고서)|주식등의대량보유상황보고서|'
    r'임원[ㆍ·및]*주요주주(?:특정증권등소유상황보고서|거래계획보고서)|주식등의보유상황보고서'
)
def require(ok, label):
    if not ok:
        raise ValueError(label)

def collect(paths):
    total, date = None, None
    filings, seen = [], set()
    for index, path in enumerate(paths, 1):
        soup = BeautifulSoup(path.read_text('utf-8'), 'html.parser')
        selected = datetime.strptime(soup.select_one('#selectDate')['value'], '%Y.%m.%d').date().isoformat()
        require(date is None or date == selected, 'Mixed list dates')
        date = selected
        info = soup.select_one('.pageInfo')
        if info is None:
            empty = soup.select_one('#totalCnt[value="0"]')
            require(index == 1 and len(paths) == 1 and empty and
                    any(td.get_text(strip=True) == '검색된 자료가 없습니다.' for td in soup.select('tbody td'))
                    and not soup.select('a[id^="r_"]'), 'Unconfirmed empty result')
            total = 0
            continue
        page, last, n = [int(v) for v in re.findall(r'\d+', info.get_text().replace(',', ''))]
        require(n > 0 and page == index and last == len(paths) and (total is None or n == total), 'Page sequence or total changed')
        total = n
        for link in soup.select('table tr td a[id^="r_"]'):
            cells = link.find_parent('tr').select('td')
            day = datetime.strptime(cells[4].get_text(strip=True), '%Y.%m.%d').date().isoformat()
            no = link['id'][2:]
            require(re.fullmatch(r'\d{14}', no) and no not in seen and link.get('href') == '/dsaf001/main.do?rcpNo=' + no, 'Invalid or repeated receipt')
            seen.add(no)
            # The portal may also display updates to previously filed reports.
            if day != date:
                continue
            title = ' '.join(link.get_text(strip=True).split())
            if OWNERSHIP.search(re.sub(r'\s+', '', title)):
                continue
            company = cells[1].select_one('a')
            name = company.get_text(strip=True)
            code = re.search(r"'(\d{8})'", company['href'])
            require(code and title and name, 'Missing corporate identity or title')
            filings.append(dict(corpCode=code[1], companyName=name, title=title, rceptNo=no,
                                sourceUrl='https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+no))
    require(date and len(seen) == total, 'Missing filing or page')
    stamp = datetime.fromtimestamp(max(p.stat().st_mtime for p in paths), timezone(timedelta(hours=9)))
    return dict(date=date, checkedAt=stamp.isoformat(), count=len(filings),
                source='DART_RECENT', originalCount=total, filings=filings)

if __name__ == '__main__':
    data = collect([Path(x) for x in sys.argv[1:]])
    out = Path(__file__).resolve().parents[1] / '.local' / 'dart-recent.json'
    out.parent.mkdir(exist_ok=True)
    temp = out.with_suffix('.tmp')
    temp.write_text(json.dumps(data, ensure_ascii=False), 'utf8')
    temp.replace(out)
    print(data['date'], data['checkedAt'], data['originalCount'], '->', data['count'])
