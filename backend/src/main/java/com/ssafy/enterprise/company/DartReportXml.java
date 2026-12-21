package com.ssafy.enterprise.company;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;

final class DartReportXml {
    record EvidencePassage(String locator, String text) {}
    record Primary(String filename, String xml, String heading, String excerpt, String sha256,
                   List<EvidencePassage> comparisonPassages) {}
    private record Passage(String encoding, String heading, String excerpt, List<EvidencePassage> comparisonPassages) {}

    static final class ProviderError extends IOException {
        private final String status;

        private ProviderError(String status) {
            super("OpenDART 원문 응답 코드 " + status);
            this.status = status;
        }

        String status() { return status; }
    }

    private static final int MAX_XML = 64 * 1024 * 1024;
    private static final Pattern ERROR_CODE = Pattern.compile("<status>\\s*(\\d{3})\\s*</status>");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern HANGUL = Pattern.compile("[가-힣]");
    private static final Pattern BARE_AMP = Pattern.compile("&(?!#[xX][0-9A-Fa-f]+;|#[0-9]+;|[A-Za-z_:][A-Za-z0-9_.:-]*;)");
    private static final Pattern LITERAL_LT = Pattern.compile("<(?!(?:/?[A-Za-z_][A-Za-z0-9_.:-]*(?=[\\s/>])|!|\\?))");
    private static final Pattern ENG_OPEN_QUOTE = Pattern.compile("(\\sENG=\")\"(?=[^\"\\s>])");

    static Primary read(byte[] archive, String receipt) throws IOException {
        return read(archive, receipt, false);
    }

    static Primary read(byte[] archive, String receipt, boolean includeTechnology) throws IOException {
        if (!receipt.matches("[0-9]{14}")) throw new IOException("공시 접수번호 형식 오류");
        if (archive.length < 4 || archive[0] != 'P' || archive[1] != 'K') {
            var status = ERROR_CODE.matcher(new String(archive, 0, Math.min(archive.length, 8192), StandardCharsets.UTF_8));
            if (status.find()) throw new ProviderError(status.group(1));
            throw new IOException("공시 원문 응답이 ZIP 형식이 아닙니다.");
        }
        Path temp = Files.createTempFile("dart-report-", ".zip");
        try {
            Files.write(temp, archive);
            try (ZipFile zip = new ZipFile(temp.toFile(), Charset.forName("MS949"))) {
                var xmlFiles = zip.stream().filter(e -> !e.isDirectory() && e.getName().toLowerCase(Locale.ROOT).endsWith(".xml")).toList();
                var exact = xmlFiles.stream().filter(e -> basename(e).equalsIgnoreCase(receipt + ".xml")).toList();
                if (exact.size() > 1) throw new IOException("접수번호와 일치하는 주 XML이 여러 개입니다.");
                ZipEntry primary;
                if (exact.size() == 1) {
                    primary = exact.getFirst();
                } else {
                    var candidates = xmlFiles.stream().filter(e -> basename(e).startsWith(receipt + "_")).toList();
                    if (candidates.size() == 1) primary = candidates.getFirst();
                    else if (xmlFiles.size() == 1) primary = xmlFiles.getFirst();
                    else throw new IOException("공시 ZIP에서 주 XML 파일을 특정할 수 없습니다.");
                }
                if (primary.getSize() < 1 || primary.getSize() > MAX_XML) throw new IOException("공시 XML 크기 한도 초과");
                byte[] bytes;
                try (var in = zip.getInputStream(primary)) {
                    bytes = in.readNBytes((int) primary.getSize() + 1);
                }
                var crc = new CRC32();
                crc.update(bytes);
                if (bytes.length != primary.getSize() || crc.getValue() != primary.getCrc()) {
                    throw new IOException("공시 XML 무결성 검사 실패");
                }
                Passage passage = readPassage(bytes, includeTechnology);
                String xml = new String(bytes, Charset.forName(passage.encoding()));
                if (xml.startsWith("\uFEFF")) xml = xml.substring(1);
                return new Primary(basename(primary), xml, passage.heading(), passage.excerpt(), sha256(bytes), passage.comparisonPassages());
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static List<EvidencePassage> storedComparisonPassages(String storedXml) throws IOException {
        // The database stores decoded Unicode; a historical declaration may describe the original ZIP encoding.
        String utf8 = storedXml.replaceFirst("(?i)^\\s*<\\?xml[^?]*\\?>", "");
        return readPassage(utf8.getBytes(StandardCharsets.UTF_8), false).comparisonPassages();
    }

    private static String basename(ZipEntry entry) {
        String name = entry.getName();
        return name.substring(name.lastIndexOf('/') + 1);
    }

    private static Passage readPassage(byte[] bytes, boolean includeTechnology) throws IOException {
        try {
            return parsePassage(bytes, false, includeTechnology);
        } catch (XMLStreamException first) {
            // Some DART originals contain literal delimiters in company names and display attributes.
            // Normalize a separate reader only. The archived bytes and stored original never change.
            try {
                return parsePassage(bytes, true, includeTechnology);
            } catch (XMLStreamException second) {
                throw new IOException("공시 주 문서 XML 해석 실패" + (second.getLocation() == null ? "" : " (행 " + second.getLocation().getLineNumber() + ")"));
            }
        }
    }

    private static Passage parsePassage(byte[] bytes, boolean normalizeDisplayText, boolean includeTechnology)
            throws IOException, XMLStreamException {
        var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        var reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
        try {
            String encoding = reader.getCharacterEncodingScheme();
            if (encoding == null) encoding = reader.getEncoding();
            if (encoding == null) encoding = "UTF-8";
            if (normalizeDisplayText) {
                reader.close();
                String view = new String(bytes, Charset.forName(encoding));
                if (view.startsWith("\uFEFF")) view = view.substring(1);
                view = BARE_AMP.matcher(view).replaceAll("&amp;");
                view = LITERAL_LT.matcher(view).replaceAll("&lt;");
                view = ENG_OPEN_QUOTE.matcher(view).replaceAll("$1&quot;");
                reader = factory.createXMLStreamReader(new StringReader(view));
            }
            int depth = 0;
            String tag = "";
            int captureDepth = -1;
            int sectionDepth = -1;
            String heading = "";
            String resultHeading = "";
            String excerpt = "";
            String kind = "";
            int comparisonSectionDepth = -1;
            String comparisonHeading = "";
            var passages = new ArrayList<EvidencePassage>();
            var counts = new HashMap<String, Integer>();
            var technology = includeTechnology ? new TechnologySections() : null;
            StringBuilder value = new StringBuilder();
            while (reader.hasNext()) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("공시 XML 해석이 중단됐습니다.");
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) throw new IOException("공시 XML에 DTD가 포함되어 있습니다.");
                if (event == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    String name = reader.getLocalName().toUpperCase(Locale.ROOT);
                    if (depth == 1 && !name.equals("DOCUMENT")) throw new IOException("공시 주 문서 형식 오류");
                    if (technology != null) {
                        technology.start(name);
                        // Keep boundaries between adjacent research bullets inside a TD.
                        if (name.equals("P") && captureDepth >= 0 && "TD".equals(tag)
                                && value.length() > 0 && value.length() < 2048) value.append(' ');
                    }
                    if (captureDepth == -1 && (name.equals("TITLE") || name.equals("DOCUMENT-NAME")
                            || (technology != null && technology.accepts(name))
                            || (name.equals("P") && ((sectionDepth >= 0 && excerpt.isEmpty())
                                    || (comparisonSectionDepth >= 0 && passages.size() < 36 && counts.getOrDefault(comparisonHeading, 0) < 5))))) {
                        captureDepth = depth;
                        tag = name;
                        value.setLength(0);
                    } else if (captureDepth >= 0 && name.equals("BR") && value.length() < 2048) {
                        value.append(' ');
                    }
                } else if (captureDepth >= 0 && (reader.isCharacters() || event == XMLStreamConstants.ENTITY_REFERENCE)) {
                    String text = reader.isCharacters() ? reader.getText() : " ";
                    value.append(text, 0, Math.min(2048 - value.length(), text.length()));
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if (depth == captureDepth) {
                        String text = WHITESPACE.matcher(value).replaceAll(" ").strip();
                        if (technology != null) technology.accept(tag, text, depth, value.length() == 2048);
                        if (tag.equals("TITLE")) {
                            if (comparisonHeading(text)) {
                                comparisonSectionDepth = depth - 1;
                                comparisonHeading = text;
                            } else if (comparisonSectionDepth == depth - 1) {
                                comparisonSectionDepth = -1;
                            }
                        }
                        if (tag.equals("P") && comparisonSectionDepth >= 0 && text.length() >= 25 && HANGUL.matcher(text).find()
                                && counts.getOrDefault(comparisonHeading, 0) < 5 && passages.size() < 36) {
                            String snippet = text.substring(0, text.offsetByCodePoints(0, Math.min(460, text.codePointCount(0, text.length()))));
                            var passage = new EvidencePassage(comparisonHeading, snippet);
                            if (!passages.contains(passage)) {
                                passages.add(passage);
                                counts.merge(comparisonHeading, 1, Integer::sum);
                            }
                        }
                        if (tag.equals("DOCUMENT-NAME")) kind = text.replace(" ", "");
                        if (tag.equals("TITLE") && businessHeading(text)) {
                            sectionDepth = depth - 1;
                            heading = text;
                        } else if (tag.equals("TITLE") && sectionDepth == depth - 1) {
                            sectionDepth = -1;
                        } else if (tag.equals("P") && sectionDepth >= 0 && excerpt.isEmpty() && text.length() >= 25 && HANGUL.matcher(text).find()) {
                            excerpt = text.substring(0, text.offsetByCodePoints(0, Math.min(210, text.codePointCount(0, text.length()))));
                            resultHeading = heading;
                        }
                        captureDepth = -1;
                    }
                    if (depth == sectionDepth) sectionDepth = -1;
                    if (depth == comparisonSectionDepth) comparisonSectionDepth = -1;
                    if (technology != null) technology.end(reader.getLocalName(), depth);
                    depth--;
                }
            }
            if (List.of("사업보고서", "반기보고서", "분기보고서").stream().noneMatch(kind::contains)) {
                throw new IOException("다운로드한 XML에서 정기보고서 문서명을 확인하지 못했습니다.");
            }
            if (excerpt.isEmpty()) throw new IOException("공시 XML에서 사업 내용 문단을 확인하지 못했습니다.");
            if (technology != null) passages.addAll(technology.passages);
            return new Passage(encoding, resultHeading, excerpt, List.copyOf(passages));
        } finally {
            reader.close();
        }
    }

    // Opt-in evidence for local comparisons. Do not expand the candidate set saved
    // to the database or sent to the separate AI comparison service.
    private static final class TechnologySections {
        private final List<EvidencePassage> passages = new ArrayList<>();
        private final List<String> row = new ArrayList<>();
        private int sectionDepth = -1;
        private String heading = "", division = "", subsection = "";
        private boolean research, overview, incomplete;
        private int sectionStart;
        private int tables;
        private boolean activityTable;
        private String pendingTitle = "";
        private static final Pattern NUMBERED = Pattern.compile("^\\(\\d{1,2}\\)\\s*([^:：]{1,45})(?:[:：](.*))?$");

        void start(String name) {
            if (name.equals("TR")) row.clear();
            if (name.equals("TABLE")) {
                tables++;
                activityTable = false;
                pendingTitle = "";
            }
        }

        private void paragraph(String text, boolean truncated) {
            if (text.isBlank()) return;
            var match = NUMBERED.matcher(text);
            String content = "";
            if (match.matches()) {
                pendingTitle = match.group(1).strip();
                if (match.group(2) == null || match.group(2).isBlank()) return;
                content = match.group(2).strip();
            } else if (text.startsWith(":") || text.startsWith("：")) {
                content = text.substring(1).strip();
            }
            if (!pendingTitle.isBlank() && !truncated && content.length() >= 12 && content.length() <= 350)
                add(heading + " · 연구 주제 · " + pendingTitle, content, false);
            pendingTitle = "";
        }

        boolean accepts(String tag) {
            return sectionDepth >= 0 && !incomplete && (research ? tag.equals("TD") || tag.equals("TH")
                    || (tables == 0 && tag.equals("P")) : tag.equals("P"));
        }

        void accept(String tag, String text, int depth, boolean truncated) {
            if (tag.equals("TITLE")) {
                String title = text.replace(" ", "");
                research = title.endsWith("연구개발활동") || title.endsWith("연구개발실적");
                overview = title.endsWith("사업의개요") || title.endsWith("사업개요");
                sectionDepth = research || overview || title.endsWith("기타참고사항") ? depth - 1 : -1;
                sectionStart = passages.size();
                incomplete = false;
                heading = text;
                division = subsection = pendingTitle = "";
                activityTable = false;
            } else if (accepts(tag)) {
                if (research) {
                    if (tag.equals("P")) paragraph(text, truncated);
                    else if (truncated) invalidateSection();
                    else if (row.size() < 12) row.add(text);
                } else if (overview) {
                    if (!text.isEmpty()) add(heading + " · 본문", text, truncated);
                } else if (text.matches("\\[[^\\[\\]]{1,40}\\]")) {
                    division = text;
                    subsection = "";
                } else if (text.matches("\\([^()]{1,40}\\)")) {
                    subsection = text;
                } else if (!division.isEmpty() && !subsection.isEmpty() && !text.isEmpty()) {
                    add(heading + " · " + division + " · " + subsection, text, truncated);
                }
            }
        }

        void end(String name, int depth) {
            if (name.equalsIgnoreCase("TABLE")) {
                tables--;
                activityTable = false;
            }
            if (research && !incomplete && sectionDepth >= 0 && name.equalsIgnoreCase("TR") && row.size() >= 2 && row.size() < 12) {
                if (row.size() == 3 && row.stream().map(t -> t.replace(" ", "")).toList()
                        .equals(List.of("구분", "연구분야", "연구활동"))) {
                    activityTable = true;
                } else if (activityTable && row.size() == 3 && !row.getFirst().isBlank()
                        && row.getFirst().length() <= 45 && row.getLast().startsWith("- ")) {
                    add(heading + " · 연구 활동 · " + row.getFirst(), row.getLast(), false);
                }
                String category = row.get(row.size() - 2);
                String item = row.getLast();
                if (!category.isBlank() && category.length() <= 35 && !item.isBlank() && item.length() <= 320)
                    add(heading + " · " + category, item, false);
            }
            if (depth == sectionDepth) sectionDepth = -1;
        }

        private void add(String locator, String text, boolean truncated) {
            // Never claim a newly mentioned technology based on a partial section.
            if (truncated || passages.size() >= 240) {
                invalidateSection();
            } else if (!incomplete) {
                passages.add(new EvidencePassage(locator, text));
            }
        }

        private void invalidateSection() {
            incomplete = true;
            passages.subList(sectionStart, passages.size()).clear();
        }
    }

    private static boolean businessHeading(String text) {
        String title = text.replace(" ", "");
        return title.endsWith("사업의내용") || title.endsWith("사업의개요") || title.endsWith("사업개요")
                || title.endsWith("주요제품및서비스");
    }

    private static boolean comparisonHeading(String text) {
        String title = text.replace(" ", "");
        return businessHeading(text) || List.of("원재료및생산설비", "매출및수주상황", "위험관리및파생거래",
                "주요계약및연구개발활동", "연구개발활동", "신규사업", "사업의현황").stream().anyMatch(title::contains);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
