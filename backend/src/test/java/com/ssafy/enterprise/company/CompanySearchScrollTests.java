package com.ssafy.enterprise.company;

import java.util.List;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CompanySearchScrollTests {
    private final CompanyMapper mapper = mock(CompanyMapper.class);
    private final CompanyMapper.Filter filter = new CompanyMapper.Filter("가상산업", null, null);
    private final CompanySearchCursor codec = new CompanySearchCursor(new SecretKeySpec(new byte[32], "HmacSHA256"));
    private final CompanySearchService service = new CompanySearchService(mapper, codec);

    private static CompanyMapper.Company company(long id, String name) {
        return new CompanyMapper.Company(id, name, null, null, null, null);
    }

    @Test
    void continuationUsesLastReturnedSortKeyWithoutReloadingTheBoundaryRow() {
        var first = company(71, "가상산업");
        var second = company(72, "가상산업");
        var anchor = new CompanyMapper.SearchAfter(first.name(), first.companyId());
        when(mapper.scroll(filter, null, 2)).thenReturn(List.of(first, second));
        when(mapper.scroll(filter, anchor, 2)).thenReturn(List.of(second));

        var page = service.scroll(filter, 1, null);
        assertEquals(List.of(first), page.items());
        assertTrue(page.hasNext());
        assertEquals(anchor, codec.decode(page.nextCursor(), filter, 1));
        assertEquals(new CompanySearchService.ScrollPage(List.of(second), false, null),
                service.scroll(filter, 1, page.nextCursor()));

        verify(mapper).scroll(filter, null, 2);
        verify(mapper).scroll(filter, anchor, 2);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void anExactlyFullFinalPageAndAnEmptyPageHaveNoContinuation() {
        var exact = List.of(company(71, "가상산업"), company(72, "가상산업"));
        when(mapper.scroll(filter, null, 3)).thenReturn(exact);
        assertEquals(new CompanySearchService.ScrollPage(exact, false, null), service.scroll(filter, 2, null));
        when(mapper.scroll(filter, null, 3)).thenReturn(List.of());
        assertEquals(new CompanySearchService.ScrollPage(List.of(), false, null), service.scroll(filter, 2, null));
    }

    @Test
    void cursorWithMaximumLengthCompanyNameFitsThePublishedLimit() {
        String name = "🏢".repeat(200);
        String token = codec.encode(company(71, name), filter, 100);
        assertTrue(token.length() <= CompanySearchCursor.MAX_LENGTH);
        assertEquals(new CompanyMapper.SearchAfter(name, 71), codec.decode(token, filter, 100));
    }

    @Test
    void aCursorFromAnotherSearchOrPageSizeIsRejectedBeforeQuerying() {
        String cursor = codec.encode(company(71, "가상산업"), filter, 1);
        for (var changed : List.of(new CompanyMapper.Filter("다른 회사", null, null),
                new CompanyMapper.Filter("가상산업", "11", null),
                new CompanyMapper.Filter("가상산업", null, "DISCLOSURE"))) {
            assertThrows(CompanySearchCursor.InvalidCursor.class, () -> service.scroll(changed, 1, cursor));
        }
        assertThrows(CompanySearchCursor.InvalidCursor.class, () -> service.scroll(filter, 2, cursor));
        verifyNoInteractions(mapper);
    }
}
