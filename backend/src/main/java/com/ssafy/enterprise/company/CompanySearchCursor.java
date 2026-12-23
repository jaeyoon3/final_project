package com.ssafy.enterprise.company;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/** Carries the previous sort key, including when that company has since been deleted. */
@Component
final class CompanySearchCursor {
    private static final int TAG_BYTES = 32;
    // BIGINT + VARCHAR(200) in utf8mb4 + SHA-256 tag, encoded as unpadded Base64url.
    static final int MAX_LENGTH = (Long.BYTES + 200 * 4 + TAG_BYTES) * 4 / 3;
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
    private final SecretKey key;

    CompanySearchCursor(SecretKey key) {
        this.key = key;
    }

    String encode(CompanyMapper.Company company, CompanyMapper.Filter filter, int size) {
        byte[] name = company.name().getBytes(StandardCharsets.UTF_8);
        byte[] data = ByteBuffer.allocate(Long.BYTES + name.length)
                .putLong(company.companyId()).put(name).array();
        byte[] signed = ByteBuffer.allocate(data.length + TAG_BYTES)
                .put(data).put(tag(data, filter, size)).array();
        return BASE64.encodeToString(signed);
    }

    CompanyMapper.SearchAfter decode(String token, CompanyMapper.Filter filter, int size) {
        if (token.length() > MAX_LENGTH) throw new InvalidCursor();
        byte[] signed;
        try {
            signed = Base64.getUrlDecoder().decode(token);
        } catch (IllegalArgumentException malformed) {
            throw new InvalidCursor();
        }
        if (signed.length < Long.BYTES + TAG_BYTES || !BASE64.encodeToString(signed).equals(token)) {
            throw new InvalidCursor();
        }
        int dataLength = signed.length - TAG_BYTES;
        byte[] data = Arrays.copyOf(signed, dataLength);
        byte[] supplied = Arrays.copyOfRange(signed, dataLength, signed.length);
        if (!MessageDigest.isEqual(tag(data, filter, size), supplied)) throw new InvalidCursor();
        long id = ByteBuffer.wrap(data).getLong();
        String name = new String(data, Long.BYTES, dataLength - Long.BYTES, StandardCharsets.UTF_8);
        return new CompanyMapper.SearchAfter(name, id);
    }

    private byte[] tag(byte[] data, CompanyMapper.Filter filter, int size) {
        // Region and type come from fixed allowlists. The final free-form keyword can contain any character.
        String scope = "company-scroll-v2\n" + size + "\n" + Objects.toString(filter.region(), "")
                + "\n" + Objects.toString(filter.infoType(), "") + "\n" + filter.keyword();
        byte[] scopeBytes = scope.getBytes(StandardCharsets.UTF_8);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update(ByteBuffer.allocate(Integer.BYTES).putInt(scopeBytes.length).array());
            mac.update(scopeBytes);
            return mac.doFinal(data);
        } catch (GeneralSecurityException configurationError) {
            throw new IllegalStateException("기업 검색 커서 서명을 초기화할 수 없습니다.", configurationError);
        }
    }

    static final class InvalidCursor extends RuntimeException {
        InvalidCursor() { super("cursor"); }
    }
}
