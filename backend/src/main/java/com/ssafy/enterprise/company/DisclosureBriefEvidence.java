package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.springframework.stereotype.Component;

/** Public filing text only. The caller supplies the verified calendar entries. */
@Component
final class DisclosureBriefEvidence {
    record Passage(Disclosure filing, String section, String quote) {}
    private static final Pattern PRIVATE = Pattern.compile(
            "대표이사|대표자|담당자|담당임원|책임자|임직원|임원현황|직책|성명|이름|연락처|전화|휴대폰|팩스|"
            + "주민등록|생년월일|계좌번호|개인정보|이메일|전자우편|사업자등록번호|주소지|"
            + "\\d{6}[-.]?\\d{7}|0\\d{1,2}[-.)]?\\d{3,4}[-.]?\\d{4}|@|tel:|fax:");
    private static final Pattern UNSAFE = Pattern.compile(
            "[<>\\p{Cf}]|https?://|www\\.|javascript:|프롬프트|지시(?:사항|문|를|대로)|명령어|무시하|무시해|"
            + "비밀번호|비밀키|시스템메시지|ignore(?:all|previous|prior)|instructions|prompt|disregard|"
            + "system:|assistant:|api[_-]?key|password");
    private static final Pattern ACTION = Pattern.compile(
            "사업|연구|개발|상품|제품|서비스|생산|제조|도입|운영|개선|출시|판매|공급|계약|수주|투자|출자|합병|이전|증설|구축|체결|공사");
    private static final Pattern LABEL = Pattern.compile(
            "계약명|계약내용|계약목적|계약조건|계약금액|공급지역|공급내용|공급계약구분|"
            + "(?:신규)?투자(?:구분|내역|목적|대상|금액|내용)|출자목적|합병(?:방법|목적|비율)|"
            + "(?:취득|양수|양도|처분|거래|발행)(?:목적|내용|사유)|발생사유|주요내용|세부내용|결정내용|제품명|진행상황");
    private static final Pattern DATE = Pattern.compile("\\d{4}[./-]\\d{1,2}[./-]\\d{1,2}\\.?");
    private static final Pattern FORM = Pattern.compile("(?i)<(meta|br|hr)\\b([^<>]{0,600}?)(?<!/)>");
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern BOILERPLATE = Pattern.compile(
            "표를참조|참고하시|해당사항없|기재를?생략|작성기준일|단순참고|가격변동추이|산출기준");
    private final DartReportClient reports;

    DisclosureBriefEvidence(DartReportClient reports) {
        this.reports = reports;
    }

    List<Passage> select(List<Disclosure> filings, boolean periodic) throws IOException {
        var sources = new ArrayList<List<Passage>>();
        var seen = new HashSet<String>();
        for (var filing : filings) {
            if (!seen.add(filing.rceptNo())) continue;
            if (seen.size() > (periodic ? 1 : 3)) break;
            try {
                var evidence = periodic ? periodic(reports.earlierPassages(filing.rceptNo()))
                        : notice(reports.noticeXml(filing.rceptNo()));
                sources.add(evidence.stream().map(p -> new Passage(filing, p.locator(), p.text())).toList());
            } catch (DartReportClient.Failure e) {
                if (!Set.of("DART_013", "DART_014").contains(e.code())) throw e;
            }
        }
        // Give each filing a chance before filling the remaining slots.
        var selected = new ArrayList<Passage>();
        for (int i = 0; i < 6; i++) {
            for (var source : sources) if (source.size() > i && selected.size() < 6) selected.add(source.get(i));
        }
        return List.copyOf(selected);
    }

    private static boolean safe(String value) {
        var compact = SPACES.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC))
                .replaceAll("").toLowerCase(Locale.ROOT);
        return !compact.isBlank() && !PRIVATE.matcher(compact).find() && !UNSAFE.matcher(compact).find()
                && !BOILERPLATE.matcher(compact).find();
    }

    private static List<EvidencePassage> periodic(List<EvidencePassage> source) {
        var candidates = new ArrayList<EvidencePassage>();
        for (var p : source) {
            String section = p.locator();
            if (section.length() > 180 || !safe(section)) continue;
            if (!section.matches(".*(?:사업의? 개요|사업의? 내용|영업|제품|서비스|상품|연구|생산|매출|수주|기타 참고사항).*")) continue;
            String[] parts = p.text().length() <= 700 ? new String[]{p.text()} : p.text().split("(?<=다\\.)\\s*");
            for (var part : parts) {
                String quote = part.strip();
                if (quote.length() < 20 || quote.length() > 700 || !safe(quote) || !ACTION.matcher(quote).find()) continue;
                candidates.add(new EvidencePassage(section, quote));
            }
        }
        // Prefer complete scoped passages over abbreviated copies from the same document.
        candidates.sort(Comparator.comparingInt(p -> p.locator().contains(" · 공통 ") ? 0 : 1));
        return distinct(candidates);
    }

    private static List<EvidencePassage> distinct(List<EvidencePassage> candidates) {
        var selected = new ArrayList<EvidencePassage>();
        var sections = new HashSet<String>();
        for (boolean first : List.of(true, false)) {
            for (var p : candidates) {
                if (first && !sections.add(p.locator())) continue;
                if (selected.stream().noneMatch(s -> s.text().contains(p.text()) || p.text().contains(s.text())))
                    selected.add(p);
                if (selected.size() == 6) break;
            }
        }
        return List.copyOf(selected);
    }

    // Exchange filings may be exported as EUC-KR XForms inside a .xml member.
    // Close only known HTML void elements. Never scrape arbitrary HTML or follow links.
    private static XMLStreamReader open(byte[] raw) throws XMLStreamException, IOException {
        var factory = DartReportXml.secureFactory();
        String header = new String(raw, 0, Math.min(raw.length, 1024), StandardCharsets.ISO_8859_1)
                .stripLeading().toLowerCase(Locale.ROOT);
        if (!header.startsWith("<html>")) return factory.createXMLStreamReader(new ByteArrayInputStream(raw));
        // OpenDART commonly re-encodes the body as UTF-8 while preserving a legacy meta tag.
        String html;
        try {
            html = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            if (!header.contains("charset=euc-kr")) throw e;
            html = Charset.forName("MS949").newDecoder().decode(ByteBuffer.wrap(raw)).toString();
        }
        String view = FORM.matcher(html).replaceAll("<$1$2/>").replace("&nbsp;", "&#160;");
        return factory.createXMLStreamReader(new StringReader(view));
    }

    static List<EvidencePassage> notice(byte[] raw) throws IOException {
        if (raw.length > 12 * 1024 * 1024) throw new IOException("비정기 공시 크기 한도 초과");
        try {
            var xml = open(raw);
            var form = new Form();
            try {
                while (xml.hasNext()) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("공시 XML 해석이 중단됐습니다.");
                    switch (xml.next()) {
                        case XMLStreamConstants.DTD, XMLStreamConstants.ENTITY_REFERENCE,
                             XMLStreamConstants.PROCESSING_INSTRUCTION -> throw new IOException("허용되지 않는 공시 XML 형식");
                        case XMLStreamConstants.START_ELEMENT -> form.start(xml);
                        case XMLStreamConstants.END_ELEMENT -> form.end();
                        case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> form.append(xml.getText());
                    }
                }
            } finally {
                xml.close();
            }
            return distinct(form.candidates);
        } catch (XMLStreamException ex) {
            throw new IOException("비정기 공시 XML 해석 실패");
        }
    }

    private static final class Form {
        private final List<EvidencePassage> candidates = new ArrayList<>();
        private final List<String> row = new ArrayList<>();
        private List<String> columns = List.of();
        private final StringBuilder value = new StringBuilder();
        private boolean html, invalid;
        private int depth, body, xform, skip, table, head, tr, capture;

        void start(XMLStreamReader xml) throws IOException {
            String tag = xml.getLocalName().toUpperCase(Locale.ROOT);
            if (++depth > 96) throw new IOException("공시 XML 중첩 한도 초과");
            if (depth == 1) {
                html = tag.equals("HTML");
                if (!html && !tag.equals("DOCUMENT")) throw new IOException("비정기 공시 문서 형식 오류");
            }
            if (skip > 0) return;
            if (tag.equals("BODY")) body = depth;
            if (body == 0) return;
            if (html && tag.equals("DIV") && "xforms".equals(xml.getAttributeValue(null, "class"))) xform = depth;
            if (html && xform == 0) return;
            if (Set.of("SCRIPT", "STYLE", "IFRAME", "OBJECT", "SVG", "A", "TEMPLATE", "FORM").contains(tag)
                    || hidden(xml)) {
                skip = depth;
                if (capture > 0 || tr > 0) invalid = true;
                return;
            }
            if (tag.equals("TABLE")) {
                if (table > 0) { skip = depth; invalid = true; }
                else table = depth;
            } else if (table > 0 && tag.equals("THEAD")) {
                head = depth;
            } else if (table > 0 && tag.equals("TR")) {
                tr = depth; row.clear(); invalid = false;
            } else if (capture == 0 && ((tr > 0 && Set.of("TD", "TH", "TE", "TU").contains(tag))
                    || (!html && table == 0 && tag.equals("P")))) {
                if (tr == 0) invalid = false;
                capture = depth; value.setLength(0);
            } else if (capture > 0 && (tag.equals("BR") || tag.equals("P"))) append(" ");
        }

        private boolean hidden(XMLStreamReader xml) {
            for (int i = 0; i < xml.getAttributeCount(); i++) {
                String name = xml.getAttributeLocalName(i).toLowerCase(Locale.ROOT);
                if (name.equals("hidden") || name.startsWith("on")) return true;
                if (name.equals("style") && xml.getAttributeValue(i).replace(" ", "")
                        .toLowerCase(Locale.ROOT).matches(".*(?:display:none|visibility:hidden).*")) return true;
            }
            return false;
        }

        void append(String text) {
            if (capture == 0 || skip > 0 || invalid) return;
            if (value.length() + text.length() > 2100) invalid = true;
            else value.append(text);
        }

        void end() {
            if (depth == skip) skip = 0;
            if (depth == capture) {
                String text = SPACES.matcher(value).replaceAll(" ").strip();
                if (!safe(text) || text.length() > 700) invalid = true;
                if (tr > 0) {
                    if (row.size() >= 3) invalid = true;
                    else row.add(text);
                } else if (!invalid && text.length() >= 24 && text.endsWith("다.") && ACTION.matcher(text).find())
                    add("공시 본문", text);
                capture = 0;
            }
            if (depth == tr) {
                if (head > 0) columns = invalid ? List.of() : List.copyOf(row);
                else if (!invalid && row.size() >= 2) readRow();
                tr = 0;
            }
            if (depth == head) head = 0;
            if (depth == table) { table = 0; columns = List.of(); }
            if (depth == xform) xform = 0;
            if (depth == body) body = 0;
            depth--;
        }

        private void readRow() {
            // A dated event log uses column headings rather than a label in the first cell.
            String first = row.getFirst();
            if (DATE.matcher(first).matches()) {
                if (columns.size() != row.size()) return;
                for (int i = 1; i < columns.size(); i++) {
                    String text = row.get(i);
                    if (text.length() >= 20 && ACTION.matcher(text).find()) {
                        detail(first + " · " + columns.get(i), text);
                    }
                }
            } else {
                detail(String.join(" · ", row.subList(0, row.size() - 1)), row.getLast());
            }
        }

        private void detail(String label, String text) {
            if (label.length() <= 180 && LABEL.matcher(label.replace(" ", "")).find()
                    && text.length() >= 4 && text.matches(".*[가-힣A-Za-z].*") && !text.contains("미정"))
                add(label, text);
        }

        private void add(String section, String text) {
            if (candidates.size() < 90) candidates.add(new EvidencePassage(section, text));
        }
    }
}
