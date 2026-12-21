package com.ssafy.enterprise.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:application_api_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.sql.init.schema-locations=classpath:auth-pdf-test.sql,classpath:application-api-test.sql"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class ApplicationApiTest {
    private static final String URL = "/api/v1/applications";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationService applications;

    @Test
    void comparesStoredDocumentIdsByValueAndOnlyForTheirOwner() throws Exception {
        String owner = login("c-docs-owner@example.com");
        String other = login("c-docs-other@example.com");
        long ownerId = jdbc.queryForObject("SELECT user_id FROM users WHERE email='c-docs-owner@example.com'", Long.class);
        jdbc.update("INSERT INTO companies VALUES (102,'문서 변경 테스트')");
        for (long document : new long[]{211L, 212L, 4_000_000_000L}) {
            jdbc.update("INSERT INTO documents(document_id,user_id,document_type,file_name,file_path) VALUES(?,?,'PDF','test.pdf','test')",
                    document, ownerId);
        }
        String created = mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"companyId":102,"roleName":"개발","documentIds":[4000000000,211]}
                        """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).path("applicationId").asLong();
        String path = URL + "/" + id;
        var snapshot = applications.prepareGeneration(id, ownerId, 1, 211L).snapshot();
        var stored = json.createObjectNode();
        stored.set("applicationInput", snapshot);
        stored.putObject("generation").put("inputFingerprint", "same-model-and-materials");
        jdbc.update("INSERT INTO guides(guide_id,application_id,result_json) VALUES(311,?,?)", id, stored.toString());
        assertThat(applications.reusableGuide(id, ownerId, snapshot, "same-model-and-materials")).isEqualTo(311L);
        assertThat(applications.reusableGuide(id, ownerId, snapshot, "new-materials")).isNull();
        var alternate = applications.prepareGeneration(id, ownerId, 1, 4_000_000_000L);
        assertThat(applications.reusableGuide(id, ownerId, alternate.snapshot(), "same-model-and-materials")).isNull();
        assertThatThrownBy(() -> applications.reusableGuide(id, ownerId + 1, snapshot, "same-model-and-materials"))
                .isInstanceOf(com.ssafy.enterprise.guide.ai.GuideGenerationException.class);

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changeReasons").isEmpty())
                .andExpect(jsonPath("$.guides[0].changeReasons").isEmpty());
        mvc.perform(get("/api/v1/guides/311").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changeReasons").isEmpty());
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedRevision\":1,\"documentIds\":[211,4000000000]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.changeReasons").isEmpty());
        String replacement = "{\"expectedRevision\":1,\"documentIds\":[212,4000000000]}";
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, other).contentType(MediaType.APPLICATION_JSON)
                .content(replacement)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/guides/311").header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content(replacement)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.postingVersion").value(1)).andExpect(jsonPath("$.changeReasons.length()").value(1))
                .andExpect(jsonPath("$.changeReasons[0]").value("DOCUMENTS_CHANGED"));
        mvc.perform(get("/api/v1/guides/311").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changeReasons.length()").value(1))
                .andExpect(jsonPath("$.changeReasons[0]").value("DOCUMENTS_CHANGED"));
    }

    @Test
    void ownerCanCreateReviseReadAndDeleteWithVersionHistory() throws Exception {
        String owner = login("c-owner@example.com");
        String other = login("c-other@example.com");
        long ownerId = jdbc.queryForObject("SELECT user_id FROM users WHERE email='c-owner@example.com'", Long.class);
        long otherId = jdbc.queryForObject("SELECT user_id FROM users WHERE email='c-other@example.com'", Long.class);
        jdbc.update("INSERT INTO companies VALUES (101,'테스트 기업')");
        jdbc.update("INSERT INTO documents(document_id,user_id,document_type,file_name,file_path) VALUES(201,?,'PDF','a.pdf','a')", ownerId);
        jdbc.update("INSERT INTO documents(document_id,user_id,document_type,file_name,file_path) VALUES(202,?,'PDF','b.pdf','b')", otherId);
        String body = "{\"companyId\":101,\"roleName\":\"백엔드\",\"postingText\":\"공고 본문\",\"documentIds\":[201]}";
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, other).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("공고 본문", "https://example.com/jobs/1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ERR_POSTING_TEXT_REQUIRED"));
        String created = mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.documents[0].documentId").value(201))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).path("applicationId").asLong();
        assertThat(id).isPositive();
        String path = URL + "/" + id;
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, other)).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedRevision\":1,\"documentIds\":[202]}"))
                .andExpect(status().isNotFound());
        var snapshot = applications.prepareGeneration(id, ownerId, 1, null).snapshot();
        var history = json.createObjectNode();
        history.set("applicationInput", snapshot);
        history.putObject("generation").put("modelId", "gpt-6.1-sol");
        String stored = history.toString();
        jdbc.update("INSERT INTO guides(guide_id,application_id,result_json) VALUES(301,?,?)", id, stored);
        mvc.perform(get("/api/v1/guides/301").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.guideId").value(301))
                .andExpect(jsonPath("$.applicationInput.postingText").value("공고 본문"));
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].guides[0].selectedDocumentId").value(201))
                .andExpect(jsonPath("$.items[0].guides[0].modelId").value("gpt-6.1-sol"))
                .andExpect(jsonPath("$.items[0].guides[0].applicationRevision").value(1));
        mvc.perform(get("/api/v1/guides/301").header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedRevision\":1,\"postingText\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.postingVersion").value(2)).andExpect(jsonPath("$.recommendationBasis").value("ROLE_ONLY"))
                .andExpect(jsonPath("$.changeReasons.length()").value(1))
                .andExpect(jsonPath("$.changeReasons[0]").value("POSTING_CHANGED"));
        mvc.perform(get("/api/v1/guides/301").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changeReasons.length()").value(1))
                .andExpect(jsonPath("$.applicationInput.postingText").value("공고 본문"))
                .andExpect(jsonPath("$.changeReasons[0]").value("POSTING_CHANGED"));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.guides[0].selectedDocumentId").value(201))
                .andExpect(jsonPath("$.guides[0].applicationRevision").value(1))
                .andExpect(jsonPath("$.guides[0].modelId").value("gpt-6.1-sol"));
        assertThat(jdbc.queryForObject("SELECT result_json FROM guides WHERE guide_id=301", String.class))
                .isEqualTo(stored).doesNotContain("공고 본문");
        assertThatThrownBy(() -> applications.requireCurrentSnapshot(id, ownerId, snapshot))
                .isInstanceOf(com.ssafy.enterprise.guide.ai.GuideGenerationException.class)
                .hasMessageContaining("changed");
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedRevision\":2,\"postingText\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedRevision\":1,\"roleName\":\"새 직무\"}"))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT posting_text FROM application_revisions WHERE application_id=? AND revision=1", String.class, id))
                .isEqualTo("공고 본문");
        mvc.perform(delete("/api/v1/guides/301").header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/guides/301").header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        jdbc.update("INSERT INTO guides(guide_id,application_id,result_json) VALUES(302,?,?)", id, stored);
        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM guides WHERE application_id=?", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM application_revisions WHERE application_id=?", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM documents WHERE document_id=201", Integer.class)).isEqualTo(1);
    }

    @Test
    void keepsMultipleFilingsAndPersonalTopicsPerRevisionAndReusesTheSamePdf() throws Exception {
        var owner = login("input-owner@example.com");
        var other = login("input-other@example.com");
        long memberId = jdbc.queryForObject("SELECT user_id FROM users WHERE email='input-owner@example.com'", Long.class);
        jdbc.update("INSERT INTO companies VALUES (103,'공시 선택 테스트')");
        jdbc.update("INSERT INTO documents(document_id,user_id,document_type,file_name,file_path) VALUES(231,?,'PDF','portfolio.pdf','p')", memberId);
        var body = """
                {"companyId":103,"roleName":"백엔드","postingText":"공고 본문","documentIds":[231],
                 "disclosures":[
                   {"rceptNo":"20261116001319","title":"분기보고서","publishedOn":"2026-11-16"},
                   {"rceptNo":"20260814002448","title":"반기보고서","publishedOn":"2026-08-14"},
                   {"rceptNo":"20261116001319","title":"분기보고서","publishedOn":"2026-11-16"}],
                 "keywords":["GPUaaS"," API ","api"],"recentIssues":["가속기 통합","가속기 통합"]}
                """;
        var created = mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.disclosures.length()").value(2))
                .andExpect(jsonPath("$.disclosures[1].rceptNo").value("20260814002448"))
                .andExpect(jsonPath("$.keywords.length()").value(2))
                .andExpect(jsonPath("$.keywords[1]").value("API"))
                .andExpect(jsonPath("$.recentIssues.length()").value(1))
                .andExpect(jsonPath("$.postingText").value("공고 본문"))
                .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).path("applicationId").asLong();
        var path = URL + "/" + id;
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.items[0].disclosures[0].rceptNo").value("20261116001319"))
                .andExpect(jsonPath("$.items[0].recentIssues[0]").value("가속기 통합"));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        var prepared = applications.prepareGeneration(id, memberId, 1, 231L);
        assertThat(prepared.companyId()).isEqualTo(103);
        assertThat(prepared.receipts()).containsExactly("20261116001319", "20260814002448");
        var snapshot = prepared.snapshot();
        assertThat(snapshot.at("/preparationContext/disclosures").size()).isEqualTo(2);
        assertThat(prepared.input().postingText()).isEqualTo("공고 본문");
        assertThat(prepared.input().hasCompanyReportText()).isFalse();
        String guide = json.createObjectNode().set("applicationInput", snapshot).toString();
        jdbc.update("INSERT INTO guides(guide_id,application_id,result_json) VALUES(331,?,?)", id, guide);
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"expectedRevision":1,"keywords":["GPUaaS"," API","api"]}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.changeReasons").isEmpty());
        String clear = """
                {"expectedRevision":1,"recentIssues":[],"keywords":["Java"]}
                """;
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, other).contentType(MediaType.APPLICATION_JSON)
                .content(clear)).andExpect(status().isNotFound());
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                        .content(clear)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.postingVersion").value(1))
                .andExpect(jsonPath("$.documents[0].documentId").value(231))
                .andExpect(jsonPath("$.disclosures.length()").value(2))
                .andExpect(jsonPath("$.recentIssues").isEmpty())
                .andExpect(jsonPath("$.changeReasons.length()").value(1))
                .andExpect(jsonPath("$.changeReasons[0]").value("PREPARATION_CONTEXT_CHANGED"));
        assertThatThrownBy(() -> applications.requireCurrentSnapshot(id, memberId, snapshot))
                .isInstanceOf(com.ssafy.enterprise.guide.ai.GuideGenerationException.class);
        mvc.perform(patch(path).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                .content(clear)).andExpect(status().isConflict());
        mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"companyId":103,"roleName":"데이터","documentIds":[231]}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.documents[0].documentId").value(231))
                .andExpect(jsonPath("$.recentIssues").isEmpty()).andExpect(jsonPath("$.keywords").isEmpty())
                .andExpect(jsonPath("$.disclosures").isEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM application_preparation_context WHERE application_id=?", Integer.class, id)).isEqualTo(2);
        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM application_preparation_context WHERE application_id=?", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM documents WHERE user_id=?", Integer.class, memberId)).isEqualTo(1);
    }

    @Test
    void rejectsInvalidContextOnCreateAndUpdateWithoutChangingExistingInput() throws Exception {
        String owner = login("context-invalid@example.com");
        long member = jdbc.queryForObject("SELECT user_id FROM users WHERE email='context-invalid@example.com'", Long.class);
        jdbc.update("INSERT INTO companies VALUES (104,'입력 검증')");
        jdbc.update("INSERT INTO documents(document_id,user_id,document_type,file_name,file_path) VALUES(241,?,'PDF','sample.pdf','s')", member);
        var body = """
                {"companyId":104,"roleName":"개발","documentIds":[241]}
                """.strip();
        String created = mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner)
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).path("applicationId").asLong();
        var disclosure = """
                {"rceptNo":"20261116001319","publishedOn":"2026-11-16","title":"공시"}
                """.strip();
        for (String extra : new String[] {
                "\"disclosures\":[" + disclosure.replace("11-16", "02-30") + "]",
                "\"disclosures\":[" + disclosure.replace("20261116001319", "12") + "]",
                "\"disclosures\":[" + disclosure.replace("\"20261116001319\"", "20261116001319") + "]",
                "\"disclosures\":[" + disclosure + "," + disclosure.replace("공시","다른 제목") + "]",
                "\"disclosures\":[" + disclosure.replace("공시", "가".repeat(301)) + "]",
                "\"disclosures\":[" + (disclosure + ",").repeat(20) + disclosure + "]",
                "\"keywords\":[1]", "\"keywords\":[\"\"]", "\"keywords\":[\"" + "가".repeat(51) + "\"]",
                "\"keywords\":[" + "\"a\",".repeat(12) + "\"b\"]",
                "\"recentIssues\":[" + "\"a\",".repeat(6) + "\"b\"]",
                "\"recentIssues\":[\"" + "가".repeat(451) + "\"]", "\"recentIssues\":[null]",
                "\"unexpectedField\":true" }) {
            mvc.perform(post(URL).header(HttpHeaders.AUTHORIZATION, owner).contentType(MediaType.APPLICATION_JSON)
                    .content(body.substring(0, body.length()-1) + "," + extra + "}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(patch(URL + "/" + id).header(HttpHeaders.AUTHORIZATION, owner)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"expectedRevision\":1," + extra + "}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].revision").value(1)).andExpect(jsonPath("$.items[0].keywords").isEmpty());
    }

    private String login(String email) throws Exception {
        String credentials = "{\"email\":\"" + email + "\",\"password\":\"password123\",\"name\":\"회원\"}";
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(credentials)).andExpect(status().isCreated());
        String token = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(token).path("accessToken").asString();
    }
}
