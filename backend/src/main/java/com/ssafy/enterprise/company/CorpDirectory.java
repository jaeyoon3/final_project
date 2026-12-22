package com.ssafy.enterprise.company;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.xml.stream.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CorpDirectory {
    static final long ZIP_LIMIT = 40L * 1024 * 1024;
    private static final long XML_LIMIT = 160L * 1024 * 1024;
    private static final int BATCH_SIZE = 500;
    private static final Pattern CODE = Pattern.compile("[0-9]{8}");
    private static final Pattern STATUS = Pattern.compile("<status>\\s*([0-9]{3})\\s*</status>");
    private final CompanyMapper mapper;

    public CorpDirectory(CompanyMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public int importFile(Path file) throws IOException, XMLStreamException {
        if (Files.size(file) > ZIP_LIMIT) throw new IOException("기업 목록 ZIP 용량 한도 초과");
        try (ZipFile zip = new ZipFile(file.toFile())) {
            var entries = zip.stream().filter(e -> e.getName().equalsIgnoreCase("CORPCODE.xml")).toList();
            if (entries.size() != 1) throw new IOException("ZIP 내 CORPCODE.xml 한 개가 필요합니다.");
            ZipEntry entry = entries.getFirst();
            if (entry.getSize() < 1 || entry.getSize() > XML_LIMIT) throw new IOException("기업 목록 XML 크기 오류");
            try (var in = new CheckedInputStream(zip.getInputStream(entry), new CRC32())) {
                int rows = readRows(new XmlSizeLimit(in));
                if (in.getChecksum().getValue() != entry.getCrc()) throw new IOException("기업 목록 ZIP 무결성 검사 실패");
                return rows;
            }
        } catch (ZipException e) {
            try (InputStream in = Files.newInputStream(file)) {
                var text = new String(in.readNBytes(8192), java.nio.charset.StandardCharsets.UTF_8);
                Matcher status = STATUS.matcher(text);
                if (status.find()) throw new IOException("OpenDART 응답 코드 " + status.group(1));
            }
            throw new IOException("유효한 기업 목록 ZIP을 읽지 못했습니다.");
        }
    }

    private static class XmlSizeLimit extends FilterInputStream {
        private long count;

        XmlSizeLimit(InputStream stream) { super(stream); }

        private void count(int bytes) throws IOException {
            if (bytes > 0) count += bytes;
            if (count > XML_LIMIT) throw new IOException("기업 목록 XML 용량 한도 초과");
        }

        @Override
        public int read() throws IOException {
            int value = in.read();
            if (value != -1) count(1);
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int bytes = in.read(buffer, offset, length);
            count(bytes);
            return bytes;
        }
    }

    private int readRows(InputStream input) throws XMLStreamException, IOException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        var xml = factory.createXMLStreamReader(input);
        List<CompanyMapper.Entry> batch = new ArrayList<>(BATCH_SIZE);
        int count = 0;
        try {
            if (xml.nextTag() != XMLStreamConstants.START_ELEMENT || !xml.getLocalName().equals("result")) {
                throw new IOException("CORPCODE.xml의 루트 요소는 result여야 합니다.");
            }
            while (xml.nextTag() == XMLStreamConstants.START_ELEMENT) {
                if (!xml.getLocalName().equals("list")) throw new IOException("CORPCODE.xml의 list 요소가 필요합니다.");
                String code = null;
                String name = null;
                while (xml.nextTag() == XMLStreamConstants.START_ELEMENT) {
                    String field = xml.getLocalName();
                    String value = xml.getElementText().strip();
                    if (field.equals("corp_code")) code = value;
                    if (field.equals("corp_name")) name = value;
                }
                if (code == null || !CODE.matcher(code).matches() || name == null || name.isBlank()
                        || name.codePointCount(0, name.length()) > 200) {
                    throw new IOException("기업 식별자 또는 이름 형식 오류 (목록 " + (count + 1) + "행)");
                }
                batch.add(new CompanyMapper.Entry(code, name));
                count++;
                if (batch.size() == BATCH_SIZE) {
                    mapper.upsert(batch);
                    batch.clear();
                }
            }
            while (xml.hasNext()) xml.next();
            if (count == 0) throw new IOException("기업 목록이 비어 있습니다.");
            if (!batch.isEmpty()) mapper.upsert(batch);
            return count;
        } finally {
            xml.close();
        }
    }
}
