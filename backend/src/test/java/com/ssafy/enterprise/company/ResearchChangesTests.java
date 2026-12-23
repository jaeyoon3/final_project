package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResearchChangesTests {
    private static final String RECEIPT = "20261116000001";
    private static final String HEADING = "클라우드/인프라";
    private static final String OLD = "고성능 컴퓨팅 환경을 위한 GPUaaS 서비스 기술 개발";
    private static final String NEW = "NPU, DPU 등 AI 가속기 활용 및 GPUaaS 서비스 기술 개발";
    private static final String A = "생성형 AI 문서 검색 기술 개발";
    private static final String B = "대규모 언어 모델 평가 기술 개발";
    private static final String C = "AI 에이전트 업무 자동화 기술 개발";

    private static byte[] archive(String body) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(RECEIPT + ".xml"));
            zip.write("""
                    <DOCUMENT><DOCUMENT-NAME>분기보고서</DOCUMENT-NAME>
                    <SECTION-2><TITLE>1. 사업의 개요</TITLE>
                    <P>국내외 기업 고객을 대상으로 클라우드와 정보 시스템 구축 서비스를 제공합니다.</P></SECTION-2>
                    <SECTION-2><TITLE>6. 주요계약 및 연구개발활동</TITLE>
                    %s
                    </SECTION-2></DOCUMENT>
                    """.formatted(body).getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private static List<EvidencePassage> read(String body) throws Exception {
        return DartReportXml.read(archive(body), RECEIPT, true).comparisonPassages();
    }

    private static String split(String heading, String detail) {
        return "<P>(2) " + heading + "</P><P>: " + detail + "</P>";
    }

    private static String table(String... entries) {
        return """
                <TABLE><THEAD><TR><TH>구분</TH><TH>연구 분야</TH><TH>연구 활동</TH></TR></THEAD>
                <TBODY><TR><TD>AI</TD><TD>생성형 AI</TD><TD><P>- %s</P></TD></TR>
                <TR><TD>보안</TD><TD>네트워크 보안</TD><TD><P>- 보안 관제 자동화 기술 개발</P></TD></TR>
                </TBODY></TABLE>
                """.formatted(String.join("</P><P>- ", entries));
    }

    @Test
    void pairsNumberedResearchDescriptionsAcrossSeparateAndInlineParagraphs() throws Exception {
        var before = read(split(HEADING, OLD));
        for (String body : List.of(split(HEADING, NEW), "<P>(2) 클라우드/인프라 : " + NEW + "</P>")) {
            var changes = DisclosureHighlights.compare(before, read(body));
            assertEquals(1, changes.size());
            var change = changes.getFirst();
            assertEquals("CHANGED", change.kind());
            assertTrue(change.tags().contains("GPUaaS"));
            assertTrue(change.previousQuote().contains(OLD));
            assertTrue(change.currentQuote().contains(NEW));
        }
    }

    @Test
    void quotesAContiguousResearchPhraseInsteadOfJoiningUnrelatedWords() throws Exception {
        var before = read(split("생산 소재", "포장재 개선을 위한 원단 인장 강도 시험"));
        var after = read(split("생산 소재", "포장재 개선을 위한 Recycled Fiber 강도 시험"));
        var change = DisclosureHighlights.compare(before, after).getFirst();
        assertTrue(change.description().contains("Recycled Fiber"));
        assertTrue(change.description().contains("원단 인장"));
        assertFalse(change.description().contains("Recycled, Fiber"));
    }

    @Test
    void comparesUnlistedResearchPhrasesWithoutAssigningAJob() throws Exception {
        var before = read(split("식품 보존", "곡물 발효 온도 측정 및 보관 기간 검증"));
        var after = read(split("식품 보존", "곡물 숙성 온도 측정 및 보관 기간 검증"));
        var change = DisclosureHighlights.compare(before, after).getFirst();
        assertEquals("식품 보존", change.topic());
        assertTrue(change.description().contains("새 표현  숙성"));
        assertTrue(change.description().contains("빠진 표현  발효"));
        assertEquals(List.of("식품 보존", "연구개발"), change.tags());
        var dated = read(split("식품 보존", "2025년 1분기 보관 기간 검증, 곡물 발효 온도 측정"));
        assertTrue(DisclosureHighlights.compare(before, dated).isEmpty());
    }

    @Test
    void comparesNontechnicalBulletsWhileIgnoringDatesAndReorderedWords() throws Exception {
        String activity = "저온 발효 조건별 효모 생존율 측정";
        var before = read(table(A, B, "2024.09 저온 발효 조건별 효모 생존율 측정"));
        var after = read(table(A, B, "2025.03 조건별 효모 생존율 측정, 저온 발효"));
        assertTrue(DisclosureHighlights.compare(before, after).isEmpty());
        var change = DisclosureHighlights.compare(read(table(A, B)), read(table(A, B, activity))).getFirst();
        assertEquals(activity, change.currentQuote());
        assertEquals("ADDED", change.kind());
        assertFalse(change.tags().contains("백엔드"));
    }

    @Test
    void formattingAloneOrAnUnrelatedHeadingDoesNotEstablishAChange() throws Exception {
        var before = read(split(HEADING, OLD));
        var inline = read("<P>(2) 클라우드/인프라 : 고성능 컴퓨팅 환경을 위한 GPUaaS 서비스  기술 개발.</P>");
        assertTrue(DisclosureHighlights.compare(before, inline).isEmpty());
        assertTrue(DisclosureHighlights.compare(before, read(split("데이터 분석", NEW))).isEmpty());
    }

    @Test
    void addedAndRemovedBulletsQuoteOnlyTheCorrespondingResearchRow() throws Exception {
        var before = read(table(A, B));
        var after = read(table(A, C, B));
        var additions = DisclosureHighlights.compare(before, after);
        var removals = DisclosureHighlights.compare(after, before);
        assertEquals(1, additions.size());
        assertEquals(1, removals.size());
        var added = additions.getFirst();
        var removed = removals.getFirst();
        assertEquals("ADDED", added.kind());
        assertEquals("REMOVED", removed.kind());
        assertTrue(added.currentQuote().contains(C));
        assertTrue(removed.previousQuote().contains(C));
        for (String context : List.of(added.previousQuote(), removed.currentQuote())) {
            assertTrue(context.contains(A) || context.contains(B));
            assertFalse(context.contains(C));
            assertFalse(context.contains("보안 관제"));
        }
    }

    @Test
    void reorderingAndPunctuationAreIgnoredAndOneSharedBulletIsInsufficient() throws Exception {
        var before = read(table(A, B));
        assertTrue(DisclosureHighlights.compare(before, read(table(B + ".", A.replace("문서 검색", "문서검색")))).isEmpty());
        assertTrue(DisclosureHighlights.compare(read(table(A)), before).isEmpty());
        assertTrue(DisclosureHighlights.compare(before, read(table(B))).isEmpty());
    }

    @Test
    void extraResearchEvidenceDoesNotExpandTheDefaultDatabasePassages() throws Exception {
        var xml = archive(split(HEADING, NEW) + table(A, B, C));
        var legacy = DartReportXml.read(xml, RECEIPT).comparisonPassages();
        assertFalse(legacy.isEmpty());
        assertTrue(legacy.stream().noneMatch(p -> p.locator().contains(" · ") || p.text().contains(C)));
    }
}
