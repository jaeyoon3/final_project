package com.ssafy.enterprise.company;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CompanySearchKeywordTests {
    @Test
    void convertsCaseAndSpacesWithoutChangingKoreanOrDigits() {
        assertEquals("삼성sds", CompanySearchKeyword.compact(" 삼성 SDS "));
        assertEquals("삼성에스디에스", CompanySearchKeyword.pronounced("삼성sds"));
        assertEquals("엘지씨엔에스", CompanySearchKeyword.pronounced(CompanySearchKeyword.compact("LG CNS")));
        assertEquals("에스케이하이닉스", CompanySearchKeyword.pronounced("sk하이닉스"));
        assertEquals("씨제이제일제당", CompanySearchKeyword.pronounced("cj제일제당"));
        assertEquals("엘지2", CompanySearchKeyword.pronounced("lg2"));
        assertNull(CompanySearchKeyword.pronounced("삼성전자"));
        assertNull(CompanySearchKeyword.pronounced("00001234"));
        assertEquals("", CompanySearchKeyword.compact(" \t\u00a0"));
        assertNull(CompanySearchKeyword.pronounced(""));
    }

    @Test
    void mixedSpellingsAndBoundedAlternatives() {
        var variants = CompanySearchKeyword.phoneticVariants(CompanySearchKeyword.compact("LG CNS"));
        assertTrue(variants.contains("lg씨엔에스"));
        assertTrue(variants.contains("엘지cns"));
        assertTrue(variants.contains("엘지씨엔에스"));
        assertEquals(1, CompanySearchKeyword.phoneticVariants("삼성sds").size());
        assertTrue(CompanySearchKeyword.phoneticVariants("abcdefgh가abcdefgh").size() <= 13);
        assertTrue(CompanySearchKeyword.phoneticVariants("삼성전자").isEmpty());
    }
}
