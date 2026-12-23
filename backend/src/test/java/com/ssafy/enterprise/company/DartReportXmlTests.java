package com.ssafy.enterprise.company;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DartReportXmlTests {
    private static final String BODY = "당사는 영업 시스템과 데이터 분석 서비스를 고도화하여 운영 안정성을 높였습니다.";

    private static List<DartReportXml.EvidencePassage> common(String content) throws Exception {
        String xml = "<DOCUMENT><DOCUMENT-NAME>분기보고서</DOCUMENT-NAME><SECTION-1>"
                + "<TITLE>II. 사업의 내용</TITLE><SECTION-2><TITLE>1. 사업의 개요</TITLE>"
                + content + "</SECTION-2></SECTION-1></DOCUMENT>";
        var buffer = new ByteArrayOutputStream();
        String receipt = "20261109000001";
        try (var zip = new ZipOutputStream(buffer)) {
            zip.putNextEntry(new ZipEntry(receipt + ".xml"));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var original = DartReportXml.read(buffer.toByteArray(), receipt);
        assertThat(original.xml()).isEqualTo(xml);
        assertThat(original.comparisonPassages())
                .noneMatch(p -> p.locator().contains(" · 공통 "));
        return DartReportXml.read(buffer.toByteArray(), receipt, true).comparisonPassages().stream()
                .filter(p -> p.locator().contains(" · 공통 ")).toList();
    }

    @Test
    void preservesBusinessAndEntityBoundariesAcrossDifferentHeadingMarkup() throws Exception {
        var heading = "<P>나. 회사의 현황</P><P>(1) 영업개황</P>";
        var combined = "<P>나. 회사의 현황 <SPAN USERMARK=\"!B\">(1) 영업개황</SPAN></P>";
        var body = "<P>■ <SPAN USERMARK=\"B\">가상증권㈜</SPAN></P><P>" + BODY + "</P>"
                + "<TABLE><TR><TD><P>" + BODY + "</P></TD></TR></TABLE>"
                + "<P>■ 가상신탁㈜</P><P>" + BODY + "</P>"
                + "<P>(2) 주주 현황</P><P>" + BODY + "</P>";
        var actual = common(heading + body);
        assertThat(common("<P>■ 가상증권㈜</P>" + "<P>(1) 영업개황</P><P>" + BODY + "</P>"))
                .containsExactly(actual.getFirst());
        assertThat(actual).isEqualTo(common(combined + body)).containsExactly(
                new DartReportXml.EvidencePassage("1. 사업의 개요 · 공통 본문 · 영업개황 ■ 가상증권㈜", BODY),
                new DartReportXml.EvidencePassage("1. 사업의 개요 · 공통 본문 · 영업개황 ■ 가상신탁㈜", BODY));
    }

    @Test
    void keepsIndustryPrefixesDistinctInConsolidatedReports() throws Exception {
        var both = common("<P>" + BODY + "</P></SECTION-2><SECTION-2>"
                + "<TITLE>1. (제조업)사업의 개요</TITLE><P>" + BODY + "</P></SECTION-2><SECTION-2>"
                + "<TITLE>1. (금융업)사업의 개요</TITLE><P>" + BODY + "</P>");
        assertThat(both).extracting(DartReportXml.EvidencePassage::locator)
                .containsExactly("1. 사업의 개요 · 공통 본문", "1. (제조업)사업의 개요 · 공통 본문", "1. (금융업)사업의 개요 · 공통 본문");
    }

    @Test
    void readsOnlyExplicitTwoColumnItemsInTheCorrectCompanyScope() throws Exception {
        String row = "<TR><TD>상담</TD><TD><P>" + BODY + "</P></TD></TR>";
        String table = "<P>■ 가상주식회사</P><TABLE><TR><TH>구 분</TH><TH>주요 내용</TH></TR>" + row + "</TABLE>";
        String intro = "<P>" + BODY + "</P>";
        var text = new DartReportXml.EvidencePassage("1. 사업의 개요 · 공통 본문", BODY);
        assertThat(common(intro + table)).containsExactly(text,
                new DartReportXml.EvidencePassage("1. 사업의 개요 · 공통 항목 · ■ 가상주식회사 / 상담", BODY));
        assertThat(common(intro + table.replace(row, row + row))).containsExactly(text);
        assertThat(common(intro + table.replace(row, row.replace(BODY, "단문") + row))).containsExactly(text);
        assertThat(common(intro + table.replace("구 분", "담당자"))).containsExactly(text);
        assertThat(common(intro + table.replace("상담", "계좌번호"))).containsExactly(text);
        assertThat(common(intro + table.replace("<TD>", "<TD COLSPAN=\"2\">"))).containsExactly(text);
    }

    @Test
    void keepsLongParagraphsAndRejectsTheEntireOverflowingSection() throws Exception {
        String longText = BODY.repeat(60);
        assertThat(common("<P>" + longText + "</P>")).containsExactly(
                new DartReportXml.EvidencePassage("1. 사업의 개요 · 공통 본문", longText));
        String overflow = "<P>" + BODY + "</P><P>" + BODY.repeat(120) + "</P>";
        String next = "</SECTION-2><SECTION-2><TITLE>2. 주요 제품 및 서비스</TITLE><P>" + BODY + "</P>";
        assertThat(common(overflow + next)).containsExactly(
                new DartReportXml.EvidencePassage("2. 주요 제품 및 서비스 · 공통 본문", BODY));
    }

    @Test
    void recoversLiteralFilmTitlesWithoutFlatteningXmlElements() throws Exception {
        String xml = """
                <DOCUMENT><DOCUMENT-NAME>반기보고서</DOCUMENT-NAME>
                <SECTION-1><TITLE>1. 사업의 개요</TITLE>
                <P>영화 <BIG CAT> 및 <F1 더 무비>에 <SPAN STYLE="font">시각효과</SPAN> 제작 기술을 제공했습니다.</P>
                <P USERMARK="B">사업 주제 <New Product Innovation: Design & Technology></P>
                <TABLE><TR><TD WIDTH="746">해외 영화 <Knights of the Zodiac> 제작</TD></TR></TABLE>
                </SECTION-1></DOCUMENT>
                """;
        assertThat(DartReportXml.storedComparisonPassages(xml))
                .extracting(DartReportXml.EvidencePassage::text)
                .containsExactly("영화 <BIG CAT> 및 <F1 더 무비>에 시각효과 제작 기술을 제공했습니다.",
                        "사업 주제 <New Product Innovation: Design & Technology>");
        assertThatThrownBy(() -> DartReportXml.storedComparisonPassages(xml.replace("</TR>", "</P>")))
                .isInstanceOf(IOException.class);
    }

    @Test
    void repairsDoubledClosingQuotesOnlyInEnglishDisplayAttributes() throws Exception {
        String visible = BODY + " 표시 예시 ENG=\"표기 \"\" VALIGN=\"MIDDLE\".";
        String table = """
                <TABLE><TR>
                  <TE ENG="KDB "" VALIGN="MIDDLE" WIDTH="141" ROWSPAN="36">KDB산업은행</TE>
                  <TE WIDTH="90" ENG="Other bank"">다른 금융기관</TE>
                  <TE ENG=""/>
                </TR></TABLE>
                """;
        assertThat(common(table + "<P>" + visible + "</P>"))
                .extracting(DartReportXml.EvidencePassage::text).containsExactly(visible);
    }

    @Test
    void repairsSpacedEnglishLabelsBeforeAnotherAttributeOrTagEnd() throws Exception {
        String table = """
                <TABLE><TR>
                  <TE ENG="" Kookmin Bank Member" VALIGN="MIDDLE">금융기관</TE>
                  <TH WIDTH="100" ENG="" Another Member">다른 기관</TH>
                  <TE ENG="" VALIGN="MIDDLE">빈 영문명</TE>
                  <TE ENG="" />
                </TR></TABLE>
                """;
        String visible = BODY + " 화면 문구 ENG=\"\" Kookmin Bank Member\".";
        assertThat(common(table + "<P>" + visible + "</P>"))
                .extracting(DartReportXml.EvidencePassage::text).containsExactly(visible);
    }

    @Test
    void rejectsMalformedStructuralAttributesAndAmbiguousEnglishQuotes() {
        for (String broken : List.of("<TE ROWSPAN=\"36\"\">항목</TE>",
                "<TH ENG=\"\" Incorrect\" extra>항목</TH>", "<TE ENG=\"\" VALIGN=MIDDLE\">항목</TE>",
                "<TE ENG=\"Bank \"\" trailing text>항목</TE>", "<TE ENG=\"Bank \"\"></TD>")) {
            assertThatThrownBy(() -> common("<P>" + BODY + "</P>" + broken))
                    .isInstanceOf(IOException.class).hasMessageContaining("XML 해석 실패");
        }
    }

    @Test
    void preservesOriginalReportAndRebuildsOnlyBusinessEvidenceFromStoredXml() throws Exception {
        DartReportXmlRegression.verifyReportRoundTrip();
    }

    @Test
    void reportsDartStatusWhenTheDocumentEndpointReturnsNoFiling() {
        byte[] response = "<result><status>013</status><message>조회된 데이터가 없습니다.</message></result>"
                .getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> DartReportXml.read(response, "20260101000001"))
                .isInstanceOfSatisfying(DartReportXml.ProviderError.class,
                        error -> assertThat(error.status()).isEqualTo("013"));
    }

    @Test
    void rejectsAReportWhenOnlyTheAuditSectionHasText() {
        String xml = """
                <DOCUMENT><DOCUMENT-NAME>사업보고서</DOCUMENT-NAME><BODY>
                  <SECTION-1><TITLE>사업의 개요</TITLE></SECTION-1>
                  <SECTION-1><TITLE>감사의견</TITLE>
                    <P>외부감사인의 감사의견은 가상기업의 사업 내용에 대한 근거가 아닙니다.</P>
                  </SECTION-1>
                </BODY></DOCUMENT>
                """;

        assertThatThrownBy(() -> DartReportXml.storedComparisonPassages(xml))
                .isInstanceOf(IOException.class).hasMessageContaining("사업 내용 문단");
    }
}
