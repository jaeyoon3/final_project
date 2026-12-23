package com.ssafy.enterprise.company;

import com.ssafy.enterprise.company.DartCalendarClient.Disclosure;
import com.ssafy.enterprise.company.DisclosureBriefEvidence.Passage;
import com.ssafy.enterprise.company.DisclosureCalendarController.Calendar;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclosureBriefControllerTests {
    private static final Jwt USER = Jwt.withTokenValue("test").header("alg","HS256").subject("42").build();
    private static final Disclosure Q3 = filing("20261116000001","분기보고서 (2026.09)");
    private static final Disclosure EVENT = filing("20260801000001","주요사항보고서(회사합병결정)");
    private static final String VALID = """
        {"items":[{"id":1,"summary":"회사는 온라인 주문 후 매장에서 수령하는 서비스를 운영하고 있습니다.",
        "question":"주문과 매장 재고가 다를 때 어떻게 조정하시겠어요?"}]}
        """;
    private static final Passage FACT = new Passage(Q3,"사업의 개요","당사는 온라인 주문 후 매장 수령 서비스를 운영합니다.");
    private final ObjectMapper json = new ObjectMapper();
    private final DisclosureCalendarController calendar = mock(DisclosureCalendarController.class);
    private final DisclosureBriefEvidence evidence = mock(DisclosureBriefEvidence.class);
    private final DisclosureBriefStore store = mock(DisclosureBriefStore.class);
    private final CompanyAnalysisGms gms = mock(CompanyAnalysisGms.class, withSettings()
            .useConstructor(json, "http://127.0.0.1:1", "", "", ""));
    private final DisclosureBriefController controller = new DisclosureBriefController(calendar,evidence,store,gms,json);

    private static Disclosure filing(String id,String title) {
        return new Disclosure(id,title,LocalDate.parse(id.substring(0,8),DateTimeFormatter.BASIC_ISO_DATE),
                "https://dart.fss.or.kr/dsaf001/main.do?rcpNo="+id);
    }

    private void rows(Disclosure... rows) {
        when(calendar.calendar(1,2026,true)).thenReturn(new Calendar(2026,OffsetDateTime.now(),List.of(rows)));
    }

    @Test
    void latestPeriodAndThreeDifferentEventsExcludeAttachmentsEquityAndRepeatedCorrections() {
        var correction = filing("20260803000001","[기재정정]주요사항보고서(회사합병결정)");
        var project = filing("20260703000001","신규시설투자등");
        var contract = filing("20260915000002","단일판매ㆍ공급계약체결");
        var source = DisclosureBriefController.select(List.of(EVENT, Q3, project, correction, contract,
                filing("20261001000002","[첨부정정]회사합병결정"),
                filing("20261002000002","주식등의대량보유상황보고서"),
                filing("20261202000002","[기재정정]사업보고서 (2020.12)"),
                filing("20251202000002","영업양도결정"),filing("20260103000002","영업양수결정")),2026);
        assertTrue(source.periodic());
        assertEquals(List.of(Q3, contract, correction, project),source.filings());
    }

    @Test
    void repeatedApplicationsAreNotTreatedAsComparablePeriods() {
        var original = filing("20260626000001","자산양도등의등록신청서");
        var latest = filing("20261221000001","[기재정정]자산양도등의등록신청서");
        var notice = filing("20260625000001","자산유동화관련중요사항발생등보고서(기타)");
        var source = DisclosureBriefController.select(List.of(original, latest, notice,
                filing("20261120000001","[기재정정]자산양도등의등록신청서")), 2026);
        assertFalse(source.periodic());
        assertEquals(List.of(latest, notice), source.filings());
    }

    @Test
    void onlyAnAuthenticatedExplicitPromptCanGenerate() {
        rows(Q3);
        assertEquals(401, assertThrows(ResponseStatusException.class,
                () -> controller.analyze(null,1,2026,"BUSINESS")).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> controller.analyze(USER,1,2026,"arbitrary prompt")).getStatusCode().value());
        assertEquals(204,controller.read(1,2026,"BUSINESS").getStatusCode().value());
        verifyNoInteractions(evidence,gms);
    }

    @Test
    void oneReportNeedsNoPreviousPeriodAndChangingTheFocusDoesNotReuseTheWrongResult() throws Exception {
        rows(Q3);
        when(evidence.select(List.of(Q3),true)).thenReturn(List.of(FACT));
        when(gms.structured(anyString(),anyString())).thenReturn(json.readTree(VALID));
        var result = controller.analyze(USER,1,2026,"BUSINESS");
        assertEquals("PERIODIC",result.sourceType());
        assertEquals("SUMMARIZED",result.status());
        assertEquals(FACT.quote(),result.items().getFirst().quote());
        assertTrue(controller.analyze(USER,1,2026,"BUSINESS").reused());
        assertEquals(204,controller.read(1,2026,"INTERVIEW").getStatusCode().value());
        verify(gms).structured(anyString(),contains(FACT.quote()));
        verify(gms).structured(anyString(),contains("\"responseFormat\":\"JSON\""));
    }

    @Test
    void mixedOnlyListsActuallyReviewedSourcesAndQuestionUsesTheChosenPrompt() throws Exception {
        rows(Q3, EVENT);
        when(evidence.select(List.of(Q3),true)).thenReturn(List.of(FACT));
        when(evidence.select(List.of(EVENT),false)).thenReturn(List.of(new Passage(EVENT,"합병목적","통합 물류 사업의 운영 효율 개선")));
        when(gms.structured(anyString(),anyString())).thenReturn(json.readTree(VALID));
        var result = controller.analyze(USER,1,2026,"INTERVIEW");
        assertEquals("MIXED",result.sourceType());
        assertEquals(List.of(Q3,EVENT),result.sources());
        verify(gms).structured(contains("실전 면접 질문"),contains("통합 물류 사업"));
        verify(store).save(any(),eq(List.of(Q3.rceptNo(),EVENT.rceptNo())),eq(result.items()));
    }

    @Test
    void eventOnlyReviewCanYieldZeroWhileMissingEvidenceMakesNoPaidRequest() throws Exception {
        rows(EVENT);
        when(evidence.select(List.of(EVENT),false)).thenReturn(List.of(new Passage(EVENT,"합병목적","물류 운영 효율 개선")));
        when(gms.structured(anyString(),anyString())).thenReturn(json.readTree("{\"items\":[]}"));
        var result = controller.analyze(USER,1,2026,"BUSINESS");
        assertEquals("NO_INSIGHT",result.status());
        assertEquals("OTHER",result.sourceType());
        verify(store).save(any(),eq(List.of(EVENT.rceptNo())),eq(List.of()));
        rows(Q3);
        assertEquals("NO_SOURCE",controller.analyze(USER,1,2026,"BUSINESS").status());
        rows();
        assertEquals("NO_SOURCE",controller.analyze(USER,1,2026,"BUSINESS").status());
        verify(gms).structured(anyString(),anyString());
    }

    @Test
    void aDifferentReceiptOrStorageFailureCanNeverTriggerANewCharge() {
        rows(Q3);
        when(store.find(any())).thenReturn(Optional.of(new DisclosureBriefStore.Snapshot(List.of(EVENT.rceptNo()),List.of())))
                .thenThrow(new IllegalStateException());
        for (int i=0;i<2;i++) assertEquals(503,assertThrows(ResponseStatusException.class,
                () -> controller.analyze(USER,1,2026,"BUSINESS")).getStatusCode().value());
        verifyNoInteractions(evidence,gms);
    }

    @Test
    void transientDownloadErrorsAreRetriableAndUnknownEvidenceCannotBePublished() throws Exception {
        rows(Q3);
        when(evidence.select(List.of(Q3),true)).thenThrow(new IOException()).thenReturn(List.of(FACT));
        when(gms.structured(anyString(),anyString())).thenReturn(json.readTree(VALID.replace("\"id\":1","\"id\":7")));
        for (int i=0;i<2;i++) assertEquals(502,assertThrows(ResponseStatusException.class,
                () -> controller.analyze(USER,1,2026,"BUSINESS")).getStatusCode().value());
        verify(store,never()).save(any(),anyList(),anyList());
    }
}
