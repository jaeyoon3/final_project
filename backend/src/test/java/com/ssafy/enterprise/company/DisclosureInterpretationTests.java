package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureChangeController.Changes;
import com.ssafy.enterprise.company.DisclosureChangeController.Highlight;
import com.ssafy.enterprise.company.DisclosureChangeController.Wider;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureInterpretationTests {
    private static final Disclosure OLD = report("20260515000001", "분기보고서 (2026.03)");
    private static final Disclosure PREVIOUS = report("20260814000001", "반기보고서 (2026.06)");
    private static final Disclosure CURRENT = report("20261116000001", "분기보고서 (2026.09)");
    private static final Highlight CHANGE = new Highlight("GPUaaS", "가속기 제공 설명 변경", "6. 연구개발활동",
            "학습과 추론을 위한 GPU 자원을 제공합니다.", "서로 다른 가속기를 한 플랫폼에서 통합 제공합니다.",
            List.of("클라우드"), "CHANGED");
    private static final String INTERPRETATION = "서로 다른 가속기를 통합하는 방식이 이번 설명에서 구체화됐습니다.";
    private static final String QUESTION = "가속기별 할당 요청이 겹치면 중복 처리를 어떻게 막을까요?";
    private static final String ITEM = """
            {"id":1,"interpretation":"%s","question":"%s"}
            """.formatted(INTERPRETATION, QUESTION).strip();
    private static final String VALID = "{\"items\":[" + ITEM + "]}";
    private static final Jwt FIRST = user("101");
    private static final Jwt SECOND = user("202");

    private final ObjectMapper json = new ObjectMapper();
    private final DisclosureChangeController changes = mock(DisclosureChangeController.class);
    // Initialize the configured model name, but never run the real HTTP methods.
    private final CompanyAnalysisGms gms = mock(CompanyAnalysisGms.class, withSettings()
            .useConstructor(json, "http://127.0.0.1:1", "", "", ""));
    private final DisclosureInterpretationStore store = mock(DisclosureInterpretationStore.class);
    private final DisclosureInterpretationController api = new DisclosureInterpretationController(changes, gms, json, store);

    @Test
    void blankCompanyModelUsesSolAndExplicitOverrideReadsItsOwnCacheKey() {
        var blank = new CompanyAnalysisGms(json, "http://127.0.0.1:1", "", "", "   ");
        assertEquals("gpt-6.1-sol", blank.model);
        var other = new CompanyAnalysisGms(json, "http://127.0.0.1:1", "", "", "  gpt-6-luna ");
        assertEquals("gpt-6-luna", other.model);
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        var separate = new DisclosureInterpretationController(changes, other, json, store);
        api.read(1, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo());
        separate.read(1, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo());
        for (var model : List.of("gpt-6.1-sol", "gpt-6-luna")) {
            verify(store).find(1, PREVIOUS.rceptNo(), CURRENT.rceptNo(), model,
                    DisclosureInterpreter.VERSION, List.of(CHANGE));
        }
        verifyNoInteractions(gms);
    }

    @Test
    void publicLookupNeverGeneratesAndNewProcessCanReadSavedResult() {
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        assertEquals(204, api.read(1, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo()).getStatusCode().value());
        verifyNoInteractions(gms);
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID));
        var result = interpret(FIRST);
        verify(store).save(1, PREVIOUS.rceptNo(), CURRENT.rceptNo(), gms.model, DisclosureInterpreter.VERSION,
                List.of(CHANGE), result.items());
        when(store.find(1, PREVIOUS.rceptNo(), CURRENT.rceptNo(), gms.model, DisclosureInterpreter.VERSION,
                List.of(CHANGE))).thenReturn(java.util.Optional.of(result.items()));
        var fresh = new DisclosureInterpretationController(changes, gms, json, store);
        var saved = fresh.read(1, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo()).getBody();
        assertNotNull(saved);
        assertTrue(saved.reused());
        assertEquals(result.items(), saved.items());
        verify(gms, times(1)).structured(anyString(), anyString());
    }

    @Test
    void databaseReadFailureCannotTriggerDuplicateSpend() {
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        when(store.find(anyLong(), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenThrow(new IllegalStateException());
        status(503, () -> interpret(FIRST));
        verifyNoInteractions(gms);
    }

    private static Disclosure report(String receipt, String title) {
        var date = LocalDate.parse(receipt.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
        return new Disclosure(receipt, title, date, "https://dart.fss.or.kr/dsaf001/main.do?rcpNo=" + receipt);
    }

    private static Jwt user(String subject) {
        return Jwt.withTokenValue("test-session-" + subject).header("alg", "HS256").subject(subject).build();
    }

    private static Changes pair(Disclosure current) {
        return new Changes("CHANGED", PREVIOUS, current, List.of(), List.of(CHANGE), null);
    }

    private DisclosureInterpretationController.Result interpret(Jwt user) {
        return api.interpret(user, 1, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo());
    }

    private static void status(int expected, Executable action) {
        var error = assertThrows(ResponseStatusException.class, action);
        assertEquals(expected, error.getStatusCode().value());
    }

    @Test
    void unauthenticatedAndMalformedRequestsNeverReachTheProvider() {
        status(401, () -> interpret(null));
        status(400, () -> api.interpret(FIRST, 0, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo()));
        status(400, () -> api.interpret(FIRST, 1, 2026, "not-a-receipt", CURRENT.rceptNo()));
        verifyNoInteractions(gms);
    }

    @Test
    void stalePairCannotSpendCreditsOrReturnAnOldCachedInterpretation() {
        var corrected = report("20261117000001", "[기재정정]분기보고서 (2026.09)");
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT), pair(corrected));
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID));
        assertFalse(interpret(FIRST).reused());
        status(409, () -> interpret(FIRST));
        verify(gms).structured(anyString(), anyString());
    }

    @Test
    void missingEvidenceIsNotSentForInterpretation() {
        when(changes.changes(1, 2026)).thenReturn(
                new Changes("INSUFFICIENT", PREVIOUS, CURRENT, List.of(), List.of(), null));
        status(422, () -> interpret(FIRST));
        verifyNoInteractions(gms);
    }

    @Test
    void serverSuppliesTheOriginalTopicAndBothQuotesAndReusesThePublicResultAcrossUsers() {
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID));
        var result = interpret(FIRST);
        assertFalse(result.reused());
        assertEquals("gpt-6.1-sol", result.model());
        assertEquals(PREVIOUS.rceptNo(), result.previousRceptNo());
        assertEquals(CURRENT.rceptNo(), result.currentRceptNo());
        assertEquals(1, result.items().size());
        var item = result.items().getFirst();
        assertEquals(CHANGE.topic(), item.topic());
        assertEquals(CHANGE.kind(), item.kind());
        assertEquals(CHANGE.section(), item.section());
        assertEquals(CHANGE.previousQuote(), item.previousQuote());
        assertEquals(CHANGE.currentQuote(), item.currentQuote());
        assertEquals(INTERPRETATION, item.interpretation());
        assertEquals(QUESTION, item.question());
        var other = interpret(SECOND);
        assertTrue(other.reused());
        assertEquals(result.items(), other.items());
        var input = ArgumentCaptor.forClass(String.class);
        verify(gms).structured(anyString(), input.capture());
        assertTrue(input.getValue().contains(CHANGE.previousQuote()));
        assertTrue(input.getValue().contains(CHANGE.currentQuote()));
        assertFalse(input.getValue().contains(FIRST.getTokenValue()));
    }

    @Test
    void widerComparisonKeepsTheOldestAndLatestReceiptsTogether() {
        var wider = new Wider(OLD, CURRENT, List.of(), List.of(CHANGE));
        when(changes.changes(1, 2026)).thenReturn(
                new Changes("NO_MATCH", PREVIOUS, CURRENT, List.of(), List.of(), null, wider, List.of()));
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID));
        var result = api.interpret(FIRST, 1, 2026, OLD.rceptNo(), CURRENT.rceptNo());
        assertEquals(OLD.rceptNo(), result.previousRceptNo());
        assertEquals(CURRENT.rceptNo(), result.currentRceptNo());
        assertEquals(CHANGE.previousQuote(), result.items().getFirst().previousQuote());
    }

    @Test
    void explicitEmptySelectionIsSharedWithoutSavingAFakeInterpretation() {
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree("{\"items\":[]}"));
        var result = interpret(FIRST);
        assertEquals("NO_MATERIAL_CHANGE", result.status());
        assertTrue(result.items().isEmpty());
        assertFalse(result.reused());
        var cached = api.read(1, 2026, PREVIOUS.rceptNo(), CURRENT.rceptNo()).getBody();
        assertNotNull(cached);
        assertEquals(result.status(), cached.status());
        assertTrue(cached.reused());
        assertTrue(interpret(SECOND).reused());
        verify(gms).structured(anyString(), anyString());
        verify(store, never()).save(anyLong(), anyString(), anyString(), anyString(), anyString(), anyList(), anyList());
    }

    @Test
    void missingItemsIsAProviderErrorAndDoesNotBlockAFollowUpRequest() {
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree("{}"), json.readTree(VALID));
        status(502, () -> interpret(FIRST));
        assertEquals("INTERPRETED", interpret(FIRST).status());
        verify(gms, times(2)).structured(anyString(), anyString());
    }

    @Test
    void rejectsUnknownOrDuplicateEvidenceIdsAndMalformedResponses() {
        when(changes.changes(1, 2026)).thenReturn(pair(CURRENT));
        when(gms.structured(anyString(), anyString())).thenReturn(
                json.readTree(VALID.replace("\"id\":1", "\"id\":2")),
                json.readTree("{\"items\":[" + ITEM + "," + ITEM + "]}"),
                json.readTree("{\"items\":{}}"));
        for (int i = 0; i < 3; i++) status(502, () -> interpret(FIRST));
        verify(gms, times(3)).structured(anyString(), anyString());
    }

    @Test
    void twoConcurrentUsersOnlyGenerateOneInterpretation() throws Exception {
        var bothReady = new CountDownLatch(2);
        when(changes.changes(1, 2026)).thenAnswer(call -> {
            bothReady.countDown();
            assertTrue(bothReady.await(5, TimeUnit.SECONDS));
            return pair(CURRENT);
        });
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> interpret(FIRST));
            var second = executor.submit(() -> interpret(SECOND));
            var a = first.get(8, TimeUnit.SECONDS);
            var b = second.get(8, TimeUnit.SECONDS);
            assertEquals(a.items(), b.items());
            assertNotEquals(a.reused(), b.reused());
        }
        verify(gms).structured(anyString(), anyString());
    }

    @Test
    void fiveUncachedCallsLimitOnlyThatUserAndDoNotBlockCacheHits() {
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID));
        for (int n = 1; n <= 6; n++) {
            var current = report("2026111600000" + n, CURRENT.title());
            when(changes.changes(n, 2026)).thenReturn(pair(current));
            if (n <= 5) assertFalse(api.interpret(FIRST, n, 2026, PREVIOUS.rceptNo(), current.rceptNo()).reused());
        }
        status(429, () -> api.interpret(FIRST, 6, 2026, PREVIOUS.rceptNo(), "20261116000006"));
        assertTrue(interpret(FIRST).reused());
        assertFalse(api.interpret(SECOND, 6, 2026, PREVIOUS.rceptNo(), "20261116000006").reused());
        verify(gms, times(6)).structured(anyString(), anyString());
    }
}
