package com.ssafy.enterprise.company;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DartReportXmlTests {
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
