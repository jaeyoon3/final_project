"""Offline regression tests for the public DART daily-list archive."""
from pathlib import Path
import unittest
from unittest.mock import Mock, patch

import recover_dart_history as history
from save_dart_day import collect


DAY = '2026-05-04'
NO = '20260504000123'
SECOND = '20260504000124'


def row(no=NO, title='분기보고서', day=DAY, href=None):
    if href is None:
        href = '/dsaf001/main.do?rcpNo=' + no
    return f"""<tr><td>09:00</td>
        <td><a href="javascript:openCorp('00126380')">삼성전자</a></td>
        <td><a id="r_{no}" href="{href}">{title}</a></td>
        <td>삼성전자</td><td>{day.replace('-', '.')}</td></tr>"""


def page(*rows, day=DAY, number=1, last=1, total=None, numbered=True):
    """Serve the same string to the page counter and to the full HTML parser."""
    if total is None:
        total = len(rows)
    info = f'<div class="pageInfo">[{number}/{last}] [총 {total}건]</div>' if numbered else ''
    path = Mock(spec=Path)
    path.read_text.return_value = f"""
        <input id="selectDate" value="{day.replace('-', '.')}">
        <input id="totalCnt" value="{total}">
        <table><tbody>{''.join(rows)}</tbody></table>{info}"""
    path.stat.return_value.st_mtime = 1700000000
    return path


EMPTY = '<tr><td colspan="5">검색된 자료가 없습니다.</td></tr>'


class DailyArchiveTests(unittest.TestCase):
    def test_zero_requires_explicit_empty_message_and_count(self):
        data = collect([page(EMPTY, numbered=False, total=0)])
        self.assertEqual(data['date'], DAY)
        self.assertEqual(data['source'], 'DART_RECENT')
        self.assertEqual((data['originalCount'], data['count'], data['filings']), (0, 0, []))

    def test_incomplete_or_contradictory_empty_page_is_not_zero(self):
        for invalid in (page(numbered=False),
                        page(EMPTY, numbered=False, total=1),
                        page(EMPTY, numbered=True, total=0),
                        page(EMPTY, row(), numbered=False, total=0)):
            with self.subTest(html=invalid.read_text.return_value), self.assertRaises(ValueError):
                collect([invalid])

    def test_missing_page_or_receipt_rejects_entire_day(self):
        for partial in (page(row(), last=2, total=2), page(row(), total=2)):
            with self.subTest(html=partial.read_text.return_value), self.assertRaises(ValueError):
                collect([partial])

    def test_fetch_rejects_a_different_selected_day(self):
        wrong = page(EMPTY, day='2026-05-03', numbered=False, total=0)
        with patch.object(history, 'retrieve', return_value=wrong), self.assertRaises(ValueError):
            history.fetch(None, DAY, None)

    def test_different_dates_across_pages_reject_the_day(self):
        with self.assertRaises(ValueError):
            collect([page(row(), last=2, total=2),
                     page(row(SECOND), number=2, last=2, total=2, day='2026-05-03')])

    def test_receipt_repeated_on_next_page_is_not_another_filing(self):
        with self.assertRaises(ValueError):
            collect([page(row(), last=2, total=2), page(row(), number=2, last=2, total=2)])

    def test_changed_total_rejects_a_moving_page_boundary(self):
        with self.assertRaises(ValueError):
            collect([page(row(), last=2, total=3), page(row(SECOND), number=2, last=2, total=2)])

    def test_prior_receipt_date_counts_towards_validation_only(self):
        earlier = row('20260430000005', day='2026-04-30')
        data = collect([page(earlier, row())])
        self.assertEqual((data['originalCount'], data['count']), (2, 1))
        self.assertEqual([item['rceptNo'] for item in data['filings']], [NO])

    def test_ownership_titles_are_removed_after_validating_the_original_total(self):
        for title in ('주식 등의 대량보유상황보고서(일반)', '임원ㆍ주요주주특정증권등소유상황보고서',
                      '최대주주등소유주식변동신고서'):
            with self.subTest(title=title):
                data = collect([page(row(title=title))])
                self.assertEqual((data['originalCount'], data['count'], data['filings']), (1, 0, []))

    def test_mismatched_receipt_or_foreign_link_is_rejected(self):
        for href in ('/dsaf001/main.do?rcpNo=' + SECOND, 'https://example.org/?rcpNo=' + NO):
            with self.subTest(href=href), self.assertRaises(ValueError):
                collect([page(row(href=href))])

    def test_fetch_reads_all_pages_in_order_and_builds_original_urls(self):
        pages = [page(row(), last=2, total=2), page(row(SECOND), number=2, last=2, total=2)]
        with patch.object(history, 'retrieve', side_effect=pages) as retrieve:
            data = history.fetch(None, DAY, None)
        self.assertEqual([call.args[2] for call in retrieve.call_args_list], [1, 2])
        self.assertEqual(data['count'], 2)
        self.assertEqual([item['sourceUrl'] for item in data['filings']],
                         ['https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + n for n in (NO, SECOND)])
