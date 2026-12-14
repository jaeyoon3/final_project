package com.ssafy.enterprise.company;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class DartReportXmlRegression {
    public static void main(String[] args) throws Exception {
        verifyReportRoundTrip();
        System.out.println("PASS 비표준 공시 XML의 사업 문단 추출과 원문 바이트 보존");
    }

    static void verifyReportRoundTrip() throws Exception {
        String body = "가상기업은 검색&클라우드 서비스를 개발하고, 표기 <개정 2026>를 포함합니다.";
        String products = "가상기업은 의료용 웨어러블 제품의 생산 설비를 두 곳에 새로 마련했습니다.";
        String unrelated = "감사의견에 관한 이 문장은 사업 관련 비교 자료에 포함하지 않습니다.";
        String xml = "<DOCUMENT><DOCUMENT-NAME>사업보고서</DOCUMENT-NAME><BODY><SECTION-1>"
                + "<TITLE ENG=\"\"Business\">1. 사업의 개요</TITLE><P>" + body
                + "</P></SECTION-1><SECTION-1><TITLE>2. 주요 제품 및 서비스</TITLE><P>" + products
                + "</P></SECTION-1><SECTION-1><TITLE>감사 의견</TITLE><P>" + unrelated + "</P></SECTION-1></BODY></DOCUMENT>";
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        String receipt = "20260101000001";
        var buffer = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(buffer)) {
            zip.putNextEntry(new ZipEntry(receipt + ".xml"));
            zip.write(bytes);
            zip.closeEntry();
        }
        var primary = DartReportXml.read(buffer.toByteArray(), receipt);
        String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        if (!primary.xml().equals(xml) || !primary.sha256().equals(expected)
                || !primary.heading().equals("1. 사업의 개요") || !primary.excerpt().equals(body)) {
            throw new AssertionError("공시 서식 문자의 파싱 또는 원문 보존 실패");
        }
        var passages = primary.comparisonPassages();
        if (passages.size() != 2 || !passages.get(0).text().equals(body)
                || !passages.get(1).text().equals(products)
                || !passages.get(1).locator().equals("2. 주요 제품 및 서비스")
                || !DartReportXml.storedComparisonPassages("<?xml version=\"1.0\" encoding=\"EUC-KR\"?>" + xml).equals(passages)) {
            throw new AssertionError("선택한 공시 절의 발췌 및 저장 원문 재가공 실패");
        }
    }
}
