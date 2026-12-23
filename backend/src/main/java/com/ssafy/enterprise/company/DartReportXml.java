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
import java.util.HashSet;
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
    // In display text a film title such as <BIG CAT> resembles an element with
    // a bare attribute. Require multiple words and exclude XML attribute syntax.
    private static final Pattern DISPLAY_TITLE = Pattern.compile(
            "<([A-Za-z][A-Za-z0-9_.:-]{0,63} [\\p{L}\\p{N}][\\p{L}\\p{N} ._:&;/-]{0,159})>");
    // A stray quote at either end of ENG is display text. Match only inside a start
    // tag, and require a new attribute or the tag end after a doubled closing quote.
    private static final String ENG_ATTRIBUTE = "<[A-Za-z_][^<>]*?\\sENG\\s*=\\s*\"";
    private static final String ATTRIBUTE_END = "(?=\\s+[A-Za-z_:][A-Za-z0-9_.:-]*\\s*=|\\s*/?>)";
    // A space can follow a stray quote inside the English label. Do not absorb
    // another attribute (ENG="" VALIGN="...") or cross a tag boundary.
    private static final Pattern ENG_OPEN_QUOTE = Pattern.compile(
            "(" + ENG_ATTRIBUTE + ")\"(?=[^\"\\s>/]|[ \\t]++[^\"<>=\\r\\n]{1,200}\"" + ATTRIBUTE_END + ")");
    private static final Pattern ENG_CLOSE_QUOTE = Pattern.compile(
            "(" + ENG_ATTRIBUTE + "[^\"<>]++)\"\"" + ATTRIBUTE_END);

    static Primary read(byte[] archive, String receipt) throws IOException {
        return read(archive, receipt, false);
    }

    static Primary read(byte[] archive, String receipt, boolean includeTechnology) throws IOException {
        var original = member(archive, receipt, false);
        byte[] bytes = original.bytes();
        Passage passage = readPassage(bytes, includeTechnology);
        String xml = new String(bytes, Charset.forName(passage.encoding()));
        if (xml.startsWith("\uFEFF")) xml = xml.substring(1);
        return new Primary(original.filename(), xml, passage.heading(), passage.excerpt(), sha256(bytes), passage.comparisonPassages());
    }

    private record Member(String filename, byte[] bytes) {}

    static byte[] noticeXml(byte[] archive, String receipt) throws IOException {
        return member(archive, receipt, true).bytes();
    }

    private static Member member(byte[] archive, String receipt, boolean strictReceipt) throws IOException {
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
                    else if (!strictReceipt && xmlFiles.size() == 1) primary = xmlFiles.getFirst();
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
                return new Member(basename(primary), bytes);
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

    static XMLInputFactory secureFactory() {
        var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        return factory;
    }

    private static Passage parsePassage(byte[] bytes, boolean normalizeDisplayText, boolean includeTechnology)
            throws IOException, XMLStreamException {
        var factory = secureFactory();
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
                view = DISPLAY_TITLE.matcher(view).replaceAll("&lt;$1&gt;");
                view = LITERAL_LT.matcher(view).replaceAll("&lt;");
                view = ENG_OPEN_QUOTE.matcher(view).replaceAll("$1&quot;");
                view = ENG_CLOSE_QUOTE.matcher(view).replaceAll("$1&quot;\"");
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
            var business = includeTechnology ? new BusinessParagraphs() : null;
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
                        business.start(name, depth, reader);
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
                } else if (reader.isCharacters() || event == XMLStreamConstants.ENTITY_REFERENCE) {
                    if (business != null) business.characters(reader);
                    if (captureDepth < 0) continue;
                    String text = reader.isCharacters() ? reader.getText() : " ";
                    value.append(text, 0, Math.min(2048 - value.length(), text.length()));
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if (depth == captureDepth) {
                        String text = WHITESPACE.matcher(value).replaceAll(" ").strip();
                        if (technology != null) technology.accept(tag, text, depth, value.length() == 2048);
                        if (tag.equals("TITLE")) {
                            if (business != null) business.title(text, depth - 1);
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
                    if (business != null) business.end(reader.getLocalName(), depth);
                    depth--;
                }
            }
            if (List.of("사업보고서", "반기보고서", "분기보고서").stream().noneMatch(kind::contains)) {
                throw new IOException("다운로드한 XML에서 정기보고서 문서명을 확인하지 못했습니다.");
            }
            if (excerpt.isEmpty()) throw new IOException("공시 XML에서 사업 내용 문단을 확인하지 못했습니다.");
            if (technology != null) passages.addAll(technology.passages);
            if (business != null) passages.addAll(business.passages);
            return new Passage(encoding, resultHeading, excerpt, List.copyOf(passages));
        } finally {
            reader.close();
        }
    }

    // Independent of both the short summary and the technology/table budget. Never feed
    // partial sections or captions from adjacent companies to the paragraph comparison.
    private static final class BusinessParagraphs {
        private static final int MAX_P = 4096, MAX_SECTION = 48_000, MAX_ROWS = 96, MAX_TOTAL = 480;
        private static final Pattern SECTION = Pattern.compile(
                "^(?:\\d{1,2}\\.)?(?:\\([^()]{1,32}\\))?(?:사업의?개요|주요(?:제품|상품)(?:및서비스)?|영업의?현황|사업의?현황|"
                + "(?:주요계약및)?연구개발(?:활동|실적)|신규사업|매출및수주상황|원재료및생산설비|기타참고사항)$");
        private static final Pattern LABEL = Pattern.compile(
                "^(?:[가-하]\\.\\s*[^()]{1,34}\\s*)?(?:\\([0-9가-하]{1,3}\\)|[가-하]\\.|\\d{1,2}\\)|[①-⑳])\\s*(.{1,50})$");
        private static final Pattern PRIVATE = Pattern.compile(
                "주주|임직원|임원현황|인적사항|성명|연락처|전화번호|계좌번호|주민등록|생년월일|전자우편|이메일|"
                + "@|\\d{6}-\\d{7}|0\\d{1,2}-\\d{3,4}-\\d{4}");
        private final List<EvidencePassage> passages = new ArrayList<>();
        private final StringBuilder paragraph = new StringBuilder();
        private int section = -1, capture = -1, table, first, size, bold = -1, boldEnd;
        private boolean blocked, outside;
        private String heading = "", subject = "", company = "";
        private TextTable rows;

        void title(String text, int parent) {
            if (table > 0) return;
            section = -1;
            String compact = text.replace(" ", "");
            if (compact.endsWith("사업의내용")) outside = false;
            else if (!outside && SECTION.matcher(compact).matches()) {
                section = parent;
                heading = text;
                subject = company = "";
                blocked = false;
                first = passages.size();
                size = 0;
            } else if (compact.matches("^[IVX]+\\..*") || PRIVATE.matcher(compact).find()) outside = true;
        }

        void start(String tag, int depth, javax.xml.stream.XMLStreamReader reader) {
            if (tag.equals("TABLE") && ++table == 1 && section >= 0 && capture < 0 && !blocked)
                rows = new TextTable();
            if (table > 0) {
                if (rows != null) rows.start(tag, reader);
                return;
            }
            if (section < 0) return;
            if (tag.equals("P")) {
                capture = depth;
                paragraph.setLength(0);
                bold = -1;
                boldEnd = 0;
            } else if (capture >= 0) {
                if (tag.equals("BR") && paragraph.length() <= MAX_P) paragraph.append(' ');
                if (tag.equals("SPAN") && boldEnd == 0 && bold < 0 && "B".equals(reader.getAttributeValue(null, "USERMARK"))
                        && paragraph.toString().strip().matches("[■◆□]?")) bold = depth;
            }
        }

        void characters(javax.xml.stream.XMLStreamReader reader) {
            if (rows != null) rows.characters(reader);
            if (capture < 0 || table > 0) return;
            if (!reader.isCharacters() || reader.getTextLength() > MAX_P - paragraph.length()) {
                passages.subList(first, passages.size()).clear();
                section = capture = -1;
                return;
            }
            paragraph.append(reader.getText());
        }

        void end(String tag, int depth) {
            if (table > 0) {
                if (rows != null) rows.end(tag);
                if (tag.equalsIgnoreCase("TABLE") && --table == 0) {
                    if (rows != null && !rows.invalid && section >= 0) {
                        if (passages.size() + rows.items.size() > Math.min(MAX_TOTAL, first + MAX_ROWS)) {
                            passages.subList(first, passages.size()).clear();
                            section = -1;
                        } else passages.addAll(rows.items);
                    }
                    rows = null;
                }
                return;
            }
            if (depth == section) section = -1;
            if (depth == bold) {
                boldEnd = paragraph.length();
                bold = -1;
            }
            if (depth != capture) return;
            capture = -1;
            if (section < 0) return;
            String text = WHITESPACE.matcher(paragraph).replaceAll(" ").strip();
            if (text.isEmpty()) return;
            size += text.length();
            if (size > MAX_SECTION || passages.size() - first >= MAX_ROWS || passages.size() >= MAX_TOTAL) {
                passages.subList(first, passages.size()).clear();
                section = -1;
                return;
            }

            // A heading can occupy its own P or share it with the first sentence in a bold SPAN.
            if (boldEnd > 0 && boldEnd < paragraph.length()
                    && label(WHITESPACE.matcher(paragraph.substring(0, boldEnd)).replaceAll(" ").strip())) {
                text = WHITESPACE.matcher(paragraph.substring(boldEnd)).replaceAll(" ").strip();
            }
            if (text.isEmpty() || label(text) || blocked) return;
            if (text.matches(".*[■◆□].*")) {
                // A second entity starts inside this P. Do not attribute the following P to its predecessor.
                blocked = true;
                return;
            }
            if (text.length() < 25 || !HANGUL.matcher(text).find() || PRIVATE.matcher(text.replace(" ", "")).find()
                    || text.startsWith("※") || !text.matches(".*[.!?。]$")) return;
            String scope = (subject + " " + company).strip();
            String locator = heading + " · 공통 본문" + (scope.isEmpty() ? "" : " · " + scope);
            passages.add(new EvidencePassage(locator, text));
        }

        private boolean label(String text) {
            if (text.isEmpty()) return false;
            if ("■◆□".indexOf(text.charAt(0)) >= 0) {
                String name = text.substring(1).strip();
                blocked = name.isBlank() || name.length() > 50 || name.contains(" · ")
                        || PRIVATE.matcher(name.replace(" ", "")).find();
                company = blocked ? "" : "■ " + name;
                return true;
            }
            var match = LABEL.matcher(text);
            if (text.matches("\\[[^\\[\\]]{1,45}\\]")) subject = text;
            else if (!text.endsWith(".") && match.matches()) subject = match.group(1).strip();
            else return false;
            // Keep the enclosing entity for nested labels such as "(1) 영업개황".
            if (text.matches("^[가-하]\\..*") || text.startsWith("[")) company = "";
            blocked = PRIVATE.matcher(subject.replace(" ", "")).find() || subject.contains(" · ");
            return true;
        }

        // Only explicit key/value tables. A merged cell or repeated label makes alignment unsafe.
        private final class TextTable {
            private final List<EvidencePassage> items = new ArrayList<>();
            private final List<String> cells = new ArrayList<>();
            private final HashSet<String> labels = new HashSet<>();
            private final StringBuilder cell = new StringBuilder();
            private boolean invalid, inCell, header;

            void start(String tag, javax.xml.stream.XMLStreamReader reader) {
                if (invalid) return;
                if (table > 1) invalid = true;
                if (tag.equals("TR")) cells.clear();
                if (tag.equals("TH") || tag.equals("TD")) {
                    if (inCell || cells.size() == 2) invalid = true;
                    for (int i = 0; i < reader.getAttributeCount(); i++) {
                        String attr = reader.getAttributeLocalName(i);
                        if ((attr.equalsIgnoreCase("ROWSPAN") || attr.equalsIgnoreCase("COLSPAN"))
                                && !"1".equals(reader.getAttributeValue(i))) invalid = true;
                    }
                    inCell = true;
                    cell.setLength(0);
                } else if (inCell && (tag.equals("P") || tag.equals("BR"))) {
                    if (cell.length() >= MAX_P) invalid = true;
                    else cell.append(' ');
                }
            }

            void characters(javax.xml.stream.XMLStreamReader reader) {
                if (invalid || !inCell) return;
                if (!reader.isCharacters() || reader.getTextLength() > MAX_P - cell.length()) invalid = true;
                else cell.append(reader.getText());
            }

            void end(String tag) {
                if (invalid) return;
                if (tag.equalsIgnoreCase("TD") || tag.equalsIgnoreCase("TH")) {
                    cells.add(WHITESPACE.matcher(cell).replaceAll(" ").strip());
                    inCell = false;
                }
                if (!tag.equalsIgnoreCase("TR")) return;
                if (cells.size() != 2) { invalid = true; return; }
                String key = cells.getFirst(), content = cells.getLast();
                if (!header) {
                    header = key.replace(" ", "").matches("구분|항목|제품명|상품명|서비스명|사업부문")
                            && content.replace(" ", "").matches("내용|주요내용|설명|주요서비스|사업내용|주요사업내용");
                    invalid = !header;
                    return;
                }
                String scope = (subject + " " + company).strip();
                String locator = heading + " · 공통 항목 · " + (scope.isEmpty() ? "" : scope + " / ") + key;
                if (key.isBlank() || key.length() > 45 || key.contains(" · ") || content.isBlank()
                        || PRIVATE.matcher((key + content).replace(" ", "")).find()
                        || labels.size() >= MAX_ROWS || !labels.add(key)) {
                    invalid = true;
                } else if (content.length() >= 12 && HANGUL.matcher(content).find()) {
                    items.add(new EvidencePassage(locator, content));
                }
            }
        }
    }

    // Opt-in evidence for local comparisons. Do not expand the candidate set saved
    // to the database or sent to the separate AI comparison service.
    private static final class TechnologySections {
        private final List<EvidencePassage> passages = new ArrayList<>();
        private final List<String> row = new ArrayList<>();
        private int sectionDepth = -1;
        private String heading = "", division = "", subsection = "";
        private boolean research, overview, services, incomplete;
        private ServiceDisclosures.Table serviceTable = ServiceDisclosures.Table.NONE;
        private boolean invalidRow;
        private int sectionStart;
        private int tables;
        private boolean activityTable;
        private String pendingTitle = "";
        private static final Pattern NUMBERED = Pattern.compile("^\\(\\d{1,2}\\)\\s*([^:：]{1,45})(?:[:：](.*))?$");

        void start(String name) {
            if (name.equals("TR")) {
                row.clear();
                invalidRow = false;
            }
            if (name.equals("TABLE")) {
                tables++;
                activityTable = false;
                serviceTable = ServiceDisclosures.Table.NONE;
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
            if (sectionDepth < 0 || incomplete) return false;
            if (services || research)
                return tag.equals("TD") || tag.equals("TH") || (tables == 0 && tag.equals("P"));
            return tag.equals("P");
        }

        void accept(String tag, String text, int depth, boolean truncated) {
            if (tag.equals("TITLE")) {
                String title = text.replace(" ", "");
                research = title.endsWith("연구개발활동") || title.endsWith("연구개발실적");
                overview = title.endsWith("사업의개요") || title.endsWith("사업개요");
                services = title.endsWith("영업의현황") || title.endsWith("영업현황")
                        || title.endsWith("주요제품및서비스") || title.endsWith("주요상품및서비스");
                sectionDepth = research || overview || services || title.endsWith("기타참고사항") ? depth - 1 : -1;
                sectionStart = passages.size();
                incomplete = false;
                heading = text;
                division = subsection = pendingTitle = "";
                activityTable = false;
                serviceTable = ServiceDisclosures.Table.NONE;
            } else if (accepts(tag)) {
                if (services) {
                    if (tag.equals("P")) {
                        // Preserve complete paragraphs only. Missing rows are never treated as deletions.
                        if (!truncated && text.length() >= 25 && ServiceDisclosures.relevant(text))
                            add(heading + " · 사업 설명", text, false);
                    } else if (truncated || row.size() == 4) invalidRow = true;
                    else row.add(text);
                } else if (research) {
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
                serviceTable = ServiceDisclosures.Table.NONE;
            }
            if (services && !incomplete && sectionDepth >= 0 && name.equalsIgnoreCase("TR")
                    && tables == 1 && !invalidRow && !row.isEmpty()) {
                if (ServiceDisclosures.isHeader(row)) serviceTable = ServiceDisclosures.table(row);
                else {
                    var item = ServiceDisclosures.readRow(heading, serviceTable, row);
                    if (item != null) add(item.locator(), item.text(), false);
                }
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
