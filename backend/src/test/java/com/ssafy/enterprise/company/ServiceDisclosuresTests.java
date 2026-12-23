package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServiceDisclosuresTests {
    private static final String ID = "20261113000001";
    private static final String FINANCE = "2. 영업의 현황";
    private static final String DIGITAL = "2. 주요 제품 및 서비스";
    private static final String START = "<TABLE><TR><TH>구 분</TH><TH>내 용</TH></TR>";
    private static final String END = "</TABLE>";
    private static final String BEFORE = "고객 본인 확인에 등록 기기와 모바일 인증을 사용합니다.";
    private static final String AFTER = "고객 본인 확인에 모바일 인증과 통합 보안 서비스를 사용합니다.";

    private static byte[] archive(String heading, String content) throws Exception {
        var xml = """
                <DOCUMENT><DOCUMENT-NAME>분기보고서</DOCUMENT-NAME>
                <SECTION-2><TITLE>1. 사업의 개요</TITLE>
                <P>전국의 고객이 지점과 온라인 채널을 통해 서비스를 이용하고 있습니다.</P></SECTION-2>
                <SECTION-2><TITLE>%s</TITLE>%s</SECTION-2></DOCUMENT>
                """.formatted(heading, content);
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(ID + ".xml"));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private static List<EvidencePassage> read(String heading, String body) throws Exception {
        return DartReportXml.read(archive(heading, body), ID, true).comparisonPassages();
    }

    private static String row(String label, String cell) {
        return "<TR><TD>" + label + "</TD><TD>" + cell + "</TD></TR>";
    }

    @Test
    void matchesSpecificDigitalServiceFieldAndPreservesExactExcerpts() throws Exception {
        var first = "<P>여러 금융기관에서 이용할 수 있는 서비스</P><P>ㅇ 본인확인: ";
        var last = "</P><P>ㅇ 고객지원: 영업시간에 운영합니다.</P>";
        var old = read(FINANCE, START + row("모바일뱅킹", first + BEFORE + last) + END);
        var now = read(FINANCE, START + row("모바일뱅킹", first + AFTER + last) + END);
        var changes = DisclosureHighlights.compare(old, now);
        assertEquals(1, changes.size());
        var change = changes.getFirst();
        assertEquals("모바일뱅킹 · 본인확인", change.topic());
        assertEquals(BEFORE, change.previousQuote());
        assertEquals(AFTER, change.currentQuote());
        assertEquals("CHANGED", change.kind());
        assertFalse(change.description().contains("출시"));
        assertTrue(ResearchChanges.interests(now).stream().anyMatch(i -> i.topic().equals("모바일뱅킹")));
    }

    @Test
    void excludesCosmeticEditsMissingRowsAndUnrelatedOrAmbiguousCells() throws Exception {
        var one = row("비대면 인증", BEFORE + " (1)");
        var two = row("비대면 인증", AFTER);
        var old = read(FINANCE, START + one + END);
        for (String body : List.of(
                START + row("비대면 인증", BEFORE.replace("모바일", "모 바 일") + " (2)") + END,
                START + row("다른 서비스", AFTER) + END,
                START + two + two + END,
                START + two.replace(AFTER, AFTER.repeat(128)) + END,
                START + END + "<TABLE>" + two + END,
                START.replace("내 용", "금액") + two + END)) {
            assertTrue(DisclosureHighlights.compare(old, read(FINANCE, body)).isEmpty());
        }
        assertTrue(DisclosureHighlights.compare(old, read("영업설비", START + two + END)).isEmpty());
    }

    @Test
    void matchesServiceDescriptionsOutsideTechnologyWithoutAssigningAnOccupation() throws Exception {
        String label = "급식 위생 점검";
        var before = read(DIGITAL, START + row(label, "급식 현장의 위생 점검과 조리 기구 세척을 지원합니다.") + END);
        var after = read(DIGITAL, START + row(label, "급식 현장의 위생 점검과 조리 기구 세척 및 식자재 검수를 지원합니다.") + END);
        var changes = DisclosureHighlights.compare(before, after);
        assertEquals(1, changes.size());
        assertEquals(List.of(label), changes.getFirst().tags());
        assertTrue(changes.getFirst().currentQuote().contains("식자재 검수"));
    }

    @Test
    void aLongListOfSubtotalsCannotCrowdOutServiceEvidence() {
        var before = new ArrayList<EvidencePassage>();
        var after = new ArrayList<EvidencePassage>();
        for (int i = 0; i < 12; i++) {
            String field = FINANCE + " · 상품 수 · 분류 " + i;
            before.add(new EvidencePassage(field, "25"));
            after.add(new EvidencePassage(field, "26"));
        }
        assertEquals(3, DisclosureHighlights.compare(before, after).size());
        String service = FINANCE + " · 서비스 · 지점 상담";
        before.add(new EvidencePassage(service, BEFORE));
        after.add(new EvidencePassage(service, AFTER));
        var changes = DisclosureHighlights.compare(before, after);
        assertEquals(List.of("지점 상담"), changes.stream().map(DisclosureChangeController.Highlight::topic).toList());
    }

    @Test
    void countsRequireTheProductHeaderExactCategoryAndIntegerUnit() throws Exception {
        String products = """
                <TABLE><TR><TH>구분</TH><TH>상품수</TH><TH>주요상품</TH><TH>주요상품의 내용</TH></TR>
                <TR><TD>인터넷/모바일서비스</TD><TD>22</TD><TD>송금</TD><TD>송금 서비스</TD></TR></TABLE>""";
        var old = read(FINANCE, products);
        var next = products.replace("22", "20");
        var changes = DisclosureHighlights.compare(old, read(FINANCE, next));
        assertEquals(1, changes.size());
        assertTrue(changes.getFirst().description().contains("22개 → 20개"));
        for (var other : List.of(next.replace("상품수", "상품금액"), next.replace("20", "20%"),
                next.replace("모바일서비스", "비대면이체"), next + next))
            assertTrue(DisclosureHighlights.compare(old, read(FINANCE, other)).isEmpty());
    }

    @Test
    void productNarrativeProvidesTopicsOnlyAndDoesNotModifyStoredReportMode() throws Exception {
        var text = "<P>당사는 제조 현장의 공정 자동화를 위해 스마트팩토리 플랫폼을 구축하고 있습니다.</P>";
        var passage = read(DIGITAL, text);
        var topic = ResearchChanges.interests(passage).getFirst();
        assertEquals("스마트팩토리", topic.topic());
        assertTrue(text.contains(topic.quote()));
        assertTrue(DisclosureHighlights.compare(passage, passage).isEmpty());
        var table = START + row("모바일뱅킹", AFTER) + END;
        assertTrue(DartReportXml.read(archive(FINANCE, table), ID).comparisonPassages().stream()
                .noneMatch(item -> item.locator().contains(" · 서비스 · ")));
        assertTrue(ResearchChanges.interests(read("3. 금융리스크", text)).isEmpty());
    }

    @Test
    void prefersSpecificProductAndBankingTopicsToGenericDirectoryEntries() throws Exception {
        String app = "<P>당사는 대표앱 예시뱅킹을 중심으로 계좌 조회와 이체 서비스를 제공합니다.</P>";
        String menu = row("모바일 인증", "자주 묻는 질문, 신청하기, 간단 사용 안내, 개발가이드 등");
        String banking = row("오픈뱅킹", "고객이 여러 은행의 계좌를 연결해 이체할 수 있는 서비스입니다.");
        var report = new ArrayList<>(read(FINANCE, START + menu + banking + END));
        report.addAll(read("1. 사업의 개요", app));
        assertEquals(List.of("예시뱅킹", "오픈뱅킹"), ResearchChanges.interests(report).stream().map(i -> i.topic()).toList());
    }

    @Test
    void comparesCloudDescriptionsWithoutTreatingPricesAsAProductChange() throws Exception {
        var header = START.replace("내 용", "서비스 현황");
        var before = read(DIGITAL, header + row("Cloud Migration", "기업 고객의 클라우드 전환과 인프라 운영을 지원합니다.") + END);
        var after = read(DIGITAL, header + row("Cloud Migration", "하이브리드 클라우드 전환과 애플리케이션 현대화를 지원합니다.") + END);
        assertEquals("Cloud Migration", DisclosureHighlights.compare(before, after).getFirst().topic());
        assertEquals("Cloud Migration", ResearchChanges.interests(after).getFirst().topic());
    }
}
