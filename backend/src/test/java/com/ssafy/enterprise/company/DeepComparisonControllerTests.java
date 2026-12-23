package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DartReportXml.EvidencePassage;
import com.ssafy.enterprise.company.DisclosureChangeController.Changes;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeepComparisonControllerTests {
    private static final String OLD = "20260814000001", NEW = "20261116000001";
    private static final Jwt USER = Jwt.withTokenValue("test").header("alg","HS256").subject("42").build();
    private static final Disclosure BEFORE = new Disclosure(OLD, "반기보고서 (2026.06)", LocalDate.of(2026,8,14), "old");
    private static final Disclosure AFTER = new Disclosure(NEW, "분기보고서 (2026.09)", LocalDate.of(2026,11,16), "new");
    private static final String PREVIOUS = "당사는 수도권 물류센터의 입고와 출고를 통합하기 위한 자동 분류 설비를 시범 운영하고 있습니다.";
    private static final String CURRENT = "당사는 수도권 물류센터의 입고와 출고를 통합하기 위한 자동 분류 설비를 모든 사업장으로 확대했습니다.";
    private static final String VALID = """
        {"items":[{"id":1,"interpretation":"자동 분류 설비를 시범 운영하던 단계에서 모든 사업장으로 확대했다고 설명합니다.",
        "question":"다른 사업장에 설비를 추가할 때 처리량은 어떻게 측정하시겠어요?"}]}
        """;
    private final ObjectMapper json = new ObjectMapper();
    private final DisclosureChangeController changes = mock(DisclosureChangeController.class);
    private final DartReportClient reports = mock(DartReportClient.class);
    private final DeepComparisonStore store = mock(DeepComparisonStore.class);
    private final CompanyAnalysisGms gms = mock(CompanyAnalysisGms.class, withSettings()
            .useConstructor(json, "http://127.0.0.1:1", "", "", ""));
    private final DeepComparisonController api = controller();

    private DeepComparisonController controller() {
        return new DeepComparisonController(changes, reports, store, gms, json);
    }

    private void setup(String current) throws Exception {
        when(changes.changes(1,2026)).thenReturn(new Changes("NO_MATCH", BEFORE, AFTER,
                List.of(), List.of(), null));
        var section = "1. 사업의 개요 · 공통 본문";
        when(reports.comparisonPassages(OLD,NEW)).thenReturn(new DartReportClient.PassagePair(
                List.of(new EvidencePassage(section, PREVIOUS)), List.of(new EvidencePassage(section, current))));
    }

    private static void status(int expected, Executable request) {
        assertEquals(expected, assertThrows(ResponseStatusException.class, request).getStatusCode().value());
    }

    @Test
    void publicMissDoesNotReadDocumentsOrRunTheModel() {
        assertEquals(204, api.read(1,2026,OLD,NEW).getStatusCode().value());
        verifyNoInteractions(gms, changes, reports);
    }

    @Test
    void unauthenticatedStaleAndUnsupportedRequestsDoNotReachTheModel() throws Exception {
        setup(PREVIOUS);
        status(401, () -> api.detect(null,1,2026,OLD,NEW));
        status(400, () -> api.detect(USER,1,2026,NEW,NEW));
        status(409, () -> api.detect(USER,1,2026,"20260515000001",NEW));
        verifyNoInteractions(reports);
        status(422, () -> api.detect(USER,1,2026,OLD,NEW));
        verifyNoInteractions(store,gms);
    }

    @Test
    void onlyTheServerSuppliesTheQuotesAndConcurrentRequestsSpendOnce() throws Exception {
        setup(CURRENT);
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(gms.structured(anyString(), anyString())).thenAnswer(call -> {
            ready.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return json.readTree(VALID);
        });
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = tasks.submit(() -> api.detect(USER,1,2026,OLD,NEW));
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            var next = tasks.submit(() -> api.detect(USER,1,2026,OLD,NEW));
            release.countDown();
            var result = first.get();
            assertEquals("DETECTED", result.status());
            assertEquals(PREVIOUS, result.items().getFirst().previousQuote());
            assertEquals(CURRENT, result.items().getFirst().currentQuote());
            assertTrue(next.get().reused());
            assertEquals(result.items(), next.get().items());
            verify(gms).structured(anyString(),contains(CURRENT));
        }
    }

    @Test
    void noMaterialResultSurvivesAControllerRestartAndIsDifferentFromAMiss() throws Exception {
        setup(CURRENT);
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree("{\"items\":[]}"));
        var empty = api.detect(USER,1,2026,OLD,NEW);
        assertEquals("NO_MATERIAL_CHANGE", empty.status());
        assertFalse(empty.reused());
        verify(store).save(eq(1L), eq(OLD), eq(NEW), anyString(), anyString(), anyList(), eq(List.of()));
        when(store.exists(anyLong(),anyString(),anyString(),anyString(),anyString())).thenReturn(true);
        when(store.find(anyLong(),anyString(),anyString(),anyString(),anyString(),anyList()))
                .thenReturn(Optional.of(List.of()));
        var restored = controller().read(1,2026,OLD,NEW).getBody();
        assertNotNull(restored);
        assertTrue(restored.reused());
        assertEquals("NO_MATERIAL_CHANGE", restored.status());
        verify(gms).structured(anyString(),anyString());
    }

    @Test
    void cannotChargeIfStoreCannotBeCheckedOrSaveAHallucinatedId() throws Exception {
        setup(CURRENT);
        when(store.find(anyLong(),anyString(),anyString(),anyString(),anyString(),anyList()))
                .thenThrow(new IllegalStateException()).thenReturn(Optional.empty());
        status(503, () -> api.detect(USER,1,2026,OLD,NEW));
        verifyNoInteractions(gms);
        when(gms.structured(anyString(), anyString())).thenReturn(json.readTree(VALID.replace("\"id\":1","\"id\":9")));
        status(502, () -> api.detect(USER,1,2026,OLD,NEW));
        verify(store,never()).save(anyLong(),anyString(),anyString(),anyString(),anyString(),anyList(),anyList());
    }
}
