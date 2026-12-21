package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureHighlightTests {
    private static final String SERVER = "6. 연구개발활동 · 서버 SSD";
    private static final String MARKET = "7. 기타 참고사항 · [부품 부문] · (시장 현황)";
    private static final String PRIOR = "Agentic AI 확산으로 메모리 수요가 늘었습니다.";
    private static final String CURRENT = "메모리 시장은 클라우드 기반 AI 에이전트의 스토리지 수요가 늘었습니다.";

    private static List<EvidencePassage> quote(String section, String value) {
        return List.of(new EvidencePassage(section, value));
    }

    private static byte[] fixture(String receipt, String stage, String market) throws Exception {
        var buffer = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(buffer)) {
            zip.putNextEntry(new ZipEntry(receipt + ".xml"));
            zip.write("""
                    <DOCUMENT><DOCUMENT-NAME>분기보고서</DOCUMENT-NAME>
                    <SECTION-2><TITLE>1. 사업의 개요</TITLE>
                    <P>국내외 기업 고객을 대상으로 하드웨어와 클라우드 서비스를 공급하고 있습니다.</P></SECTION-2>
                    <SECTION-2><TITLE>6. 연구개발활동</TITLE>
                    <TABLE><TR><TD>서버 SSD</TD><TD>ㆍ신규 제품 ZX830 %s</TD></TR></TABLE></SECTION-2>
                    <SECTION-2><TITLE>7. 기타 참고사항</TITLE>
                    <P>[부품 부문]</P><P>(시장 현황)</P><P>%s</P></SECTION-2></DOCUMENT>
                    """.formatted(stage, market).getBytes(StandardCharsets.UTF_8));
        }
        return buffer.toByteArray();
    }

    @Test
    void readsTableAndSectionWithoutChangingLegacyEvidenceAndReturnsTechOnlyChanges() throws Exception {
        var calendar = mock(DisclosureCalendarController.class);
        var client = mock(DartReportClient.class);
        var prev = new Disclosure("20260401000001", "반기보고서", LocalDate.of(2026, 4, 1), "previous");
        var next = new Disclosure("20260701000001", "분기보고서", LocalDate.of(2026, 7, 1), "current");
        var archive = fixture(prev.rceptNo(), "개발", PRIOR);
        var before = DartReportXml.read(archive, prev.rceptNo(), true).comparisonPassages();
        var after = DartReportXml.read(fixture(next.rceptNo(), "양산", CURRENT), next.rceptNo(), true).comparisonPassages();
        assertTrue(DartReportXml.read(archive, prev.rceptNo()).comparisonPassages().stream()
                .noneMatch(p -> p.text().contains("ZX830") || p.text().contains("Agentic AI")));
        when(calendar.calendar(1, 2026)).thenReturn(new DisclosureCalendarController.Calendar(
                2026, OffsetDateTime.now(), List.of(prev, next)));
        when(client.comparisonPassages(prev.rceptNo(), next.rceptNo())).thenReturn(new DartReportClient.PassagePair(before, after));
        var result = new DisclosureChangeController(calendar, client).changes(1, 2026);
        assertEquals("CHANGED", result.status());
        assertTrue(result.issues().isEmpty());
        assertEquals(2, result.highlights().size());
        var product = result.highlights().getFirst();
        assertEquals("서버 SSD ZX830", product.topic());
        assertEquals("개발 → 양산", product.description());
        assertEquals("ㆍ신규 제품 ZX830 개발", product.previousQuote());
        assertEquals("ㆍ신규 제품 ZX830 양산", product.currentQuote());
        var demand = result.highlights().getLast();
        assertEquals(MARKET, demand.section());
        assertEquals(PRIOR, demand.previousQuote());
        assertEquals(CURRENT, demand.currentQuote());
        assertTrue(demand.tags().contains("클라우드"));
    }

    @Test
    void refusesDifferentModelsSectionsAndUncertainStages() {
        var old = quote(SERVER, "신제품 XT900 개발");
        assertTrue(DisclosureHighlights.compare(old, quote(SERVER, "신제품 XT901 양산")).isEmpty());
        assertTrue(DisclosureHighlights.compare(old, quote(SERVER, "신제품 XT900 양산 예정")).isEmpty());
        assertTrue(DisclosureHighlights.compare(old, quote(SERVER + " 변경", "신제품 XT900 양산")).isEmpty());
        assertTrue(DisclosureHighlights.compare(old, old).isEmpty());
    }

    @Test
    void repeatedCloudMentionOrOtherDivisionCannotBeReportedAsNew() {
        assertTrue(DisclosureHighlights.compare(quote(MARKET, PRIOR + " 클라우드가 확대됩니다."), quote(MARKET, CURRENT)).isEmpty());
        assertTrue(DisclosureHighlights.compare(quote(MARKET, PRIOR), quote(MARKET.replace("부품", "유통"), CURRENT)).isEmpty());
        assertTrue(DisclosureHighlights.compare(quote(MARKET, PRIOR), quote(MARKET, "메모리 수요는 줄었습니다.")).isEmpty());
    }

    @Test
    void plannedAndStartedProductsMustUseExactlyTheSameProcess() {
        var before = quote(MARKET, "예정된 5나노 모바일 제품 양산에 대비했습니다.");
        assertTrue(DisclosureHighlights.compare(before, quote(MARKET, "15나노 모바일 제품 양산 시작을 알렸습니다.")).isEmpty());
        assertTrue(DisclosureHighlights.compare(before, quote(MARKET, "5나노 모바일 제품 양산 시작이 연기됐습니다.")).isEmpty());
        var result = DisclosureHighlights.compare(before, quote(MARKET, "5나노 모바일 제품 양산 시작을 알렸습니다."));
        assertEquals("5나노 모바일 제품", result.getFirst().topic());
    }
}
