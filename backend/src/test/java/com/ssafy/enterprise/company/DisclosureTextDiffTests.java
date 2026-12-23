package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisclosureTextDiffTests {
    private static final String FIRST = "당사는 선박용 신호장치를 자체 설계하여 국내외 항만 고객에게 제공하고 있습니다.";
    private static final String EXTRA = "연안에서 자율 항해 장비의 검증을 위한 전용 시험선을 운영하기 시작했습니다.";
    private static final String LAST = "각 장비는 항만별 안전점검을 마친 뒤 협력사에 전달합니다.";
    private static List<EvidencePassage> lines(String... quotes) {
        return Arrays.stream(quotes).map(q -> new EvidencePassage("2. 주요 제품 · 공통 본문 · 항만", q)).toList();
    }

    @Test
    void insertionAndOmissionRequireTwoUnchangedNeighboursInOrder() {
        var two = lines(FIRST, LAST);
        var three = lines(FIRST, EXTRA, LAST);
        var addition = DisclosureTextDiff.compare(two, three).getFirst();
        assertEquals("ADDED", addition.kind());
        assertEquals(EXTRA, addition.currentQuote());
        var removal = DisclosureTextDiff.compare(three, two).getFirst();
        assertEquals("REMOVED", removal.kind());
        assertEquals(EXTRA, removal.previousQuote());
        assertTrue(DisclosureTextDiff.compare(three, lines(LAST, EXTRA, FIRST)).isEmpty());
        assertTrue(DisclosureTextDiff.compare(three, lines(FIRST, FIRST, LAST)).isEmpty());
        assertTrue(DisclosureTextDiff.compare(three, lines(FIRST)).isEmpty());
        assertTrue(DisclosureTextDiff.compare(three, List.of()).isEmpty());
    }

    @Test
    void onlyTheSameUniqueSubjectAndCompleteSentenceCanBeCompared() {
        String next = FIRST.replace("자체 설계하여", "협력사와 공동으로 설계하여");
        var result = DisclosureTextDiff.compare(lines(FIRST), lines(next));
        assertEquals(1, result.size());
        assertEquals("CHANGED", result.getFirst().kind());
        assertEquals(next, result.getFirst().currentQuote());
        assertTrue(DisclosureTextDiff.compare(lines(FIRST, FIRST), lines(next)).isEmpty());
        assertTrue(DisclosureTextDiff.compare(lines(FIRST), lines(next.substring(0, next.length()-4))).isEmpty());
        assertTrue(DisclosureTextDiff.compare(lines(FIRST), List.of(new EvidencePassage("2. 주요 제품 · 공통 본문 · 육상", next))).isEmpty());
        assertTrue(DisclosureTextDiff.compare(lines(FIRST), lines(FIRST.replace("설계", "설 계"))).isEmpty());
        assertTrue(DisclosureTextDiff.compare(lines("2025년 " + FIRST), lines("2026년 " + FIRST)).isEmpty());
    }

    @Test
    void latestFactsAreSeparateFromChangesAndNeverUseGeneralMarketNews() {
        assertEquals(FIRST, ResearchChanges.interests(lines(FIRST)).getFirst().quote());
        assertTrue(ResearchChanges.interests(lines("최근 관광객이 늘어남에 따라 인근 항만의 공급 규모가 확대되고 있습니다.")).isEmpty());
        var old = lines("경구용 복합제로서 국내 판매 진행중입니다.");
        assertTrue(DisclosureTextDiff.compare(old, lines("경구용 복합제로서 국내 판매중입니다.")).isEmpty());
        assertTrue(DisclosureTextDiff.compare(lines(FIRST), lines(FIRST)).isEmpty());
    }

    @Test
    void punctuationAndReportingWindowAloneDoNotQualify() {
        var prior = lines("회사는 항만ㆍ운송 부문 반기에 총 200억원을 장비 임차에 투입하였습니다.");
        var now = lines("회사는 항만·운송 부문 3분기(누계)에 총 350억원을 장비 임차에 투입하였습니다.");
        assertTrue(DisclosureTextDiff.compare(prior, now).isEmpty());
    }

    @Test
    void namedTableRowsRequireUniqueIdentityRegardlessOfIndustry() {
        String locator = "사업 현황 · 공통 항목 · 야간 항로";
        var old = new EvidencePassage(locator, "야간 항로의 이상 신호를 별도 관제실에서 수기로 기록");
        var now = new EvidencePassage(locator, "야간 항로의 이상 신호와 위치 정보를 실시간으로 전송");
        var result = DisclosureTextDiff.compare(List.of(old), List.of(now));
        assertEquals("야간 항로", result.getFirst().topic());
        assertTrue(DisclosureTextDiff.compare(List.of(old, old), List.of(now)).isEmpty());
    }
}
