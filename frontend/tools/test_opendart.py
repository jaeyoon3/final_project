"""Offline tests for the Spring OpenDART archive writer. No real HTTP or archive writes."""
from datetime import date, timedelta
import json
from pathlib import Path
import unittest
from unittest.mock import Mock, patch

import save_opendart as archive


DAY = '2026-05-04'
ROOT = 'http://127.0.0.1:8080'


def filing(i):
    no = f'20260504{i:06d}'
    return dict(rceptNo=no, corpCode='00126380', companyName='삼성전자', title='분기보고서',
                sourceUrl='https://dart.fss.or.kr/dsaf001/main.do?rcpNo=' + no)


def page(number, count=11):
    start = 10 * (number - 1)
    return dict(date=DAY, page=number, count=count,
                filings=[filing(i + 1) for i in range(start, min(start + 10, count))])


class OpenDartArchiveTests(unittest.TestCase):
    def assert_rejected(self, *responses):
        with patch.object(archive, 'get', side_effect=responses), patch.object(archive, 'publish') as publish:
            with self.assertRaises(ValueError):
                archive.save_day(None, ROOT, DAY)
            publish.assert_not_called()

    def test_duplicate_across_page_boundary_does_not_replace_last_good_day(self):
        self.assert_rejected(page(1), dict(page(2), filings=[filing(1)]))

    def test_foreign_url_and_mismatched_receipt_are_rejected(self):
        for url in ['https://example.org/?rcpNo=20260504000011', filing(1)['sourceUrl']]:
            with self.subTest(url=url):
                self.assert_rejected(page(1), dict(page(2), filings=[dict(filing(11), sourceUrl=url)]))

    def test_short_or_extra_rows_wrong_page_wrong_date_and_changed_totals_are_rejected(self):
        self.assert_rejected(dict(page(1), filings=page(1)['filings'][:-1]))
        for change in [dict(filings=[]), dict(filings=[filing(11), filing(12)]),
                       dict(page=1), dict(date='2026-05-03'), dict(count=12)]:
            with self.subTest(change=change):
                self.assert_rejected(page(1), dict(page(2), **change))

    def test_complete_days_publish_once_after_the_last_page_including_exact_multiples(self):
        for count in [0, 1, 10, 11, 20, 21]:
            with self.subTest(count=count), patch.object(archive, 'publish') as publish:
                def response(session, root, endpoint, params):
                    publish.assert_not_called()
                    self.assertEqual(endpoint, 'day')
                    self.assertEqual(params['date'], DAY)
                    return page(params['page'], count)

                with patch.object(archive, 'get', side_effect=response) as get:
                    result = archive.save_day(None, ROOT, DAY)
                requests = [call.args[3]['page'] for call in get.call_args_list]
                self.assertEqual(requests, list(range(1, max(1, (count+9)//10) + 1)))
                self.assertEqual((result['source'], result['count'], result['date']), ('OPENDART_DAY', count, DAY))
                publish.assert_called_once_with(archive.OUT / (DAY + '.json'),
                                                dict(result, filings=[filing(i+1) for i in range(count)]))

    def test_failed_second_request_leaves_last_publication_untouched(self):
        with patch.object(archive, 'get', side_effect=[page(1), TimeoutError()]), \
             patch.object(archive, 'publish') as publish, self.assertRaises(TimeoutError):
            archive.save_day(None, ROOT, DAY)
        publish.assert_not_called()

    def test_replace_only_follows_successful_temporary_file_write(self):
        output = Mock(spec=Path)
        temporary = output.with_suffix.return_value
        temporary.write_text.side_effect = OSError('write failed')
        with self.assertRaises(OSError):
            archive.publish(output, page(1))
        temporary.replace.assert_not_called()
        output.write_text.assert_not_called()
        temporary.write_text.side_effect = None
        archive.publish(output, page(1))
        output.with_suffix.assert_called_with('.tmp')
        self.assertEqual(json.loads(temporary.write_text.call_args.args[0]), page(1))
        temporary.replace.assert_called_once_with(output)

    def test_365_day_activity_does_not_accept_a_missing_or_shifted_oldest_day(self):
        end = date.fromisoformat(DAY)
        oldest = end - timedelta(days=364)

        def response(session, root, endpoint, params):
            finish = date.fromisoformat(params['end'])
            days = [dict(date=str(finish - timedelta(days=i)), count=0)
                    for i in reversed(range(params['days']))]
            if finish == oldest:
                days = first
            return dict(days=days, checkedAt='2026-05-04T16:30:00+09:00')

        with patch.object(archive, 'get', side_effect=response):
            for first in [[], [dict(date=str(oldest + timedelta(days=1)), count=0)]]:
                with self.assertRaises(ValueError):
                    archive.activity(None, ROOT, end)
            first = [dict(date=str(oldest), count=0)]
            rows = archive.activity(None, ROOT, end)
            self.assertEqual([row['date'] for row in rows],
                             [str(oldest + timedelta(days=i)) for i in range(365)])
