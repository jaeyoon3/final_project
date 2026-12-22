package com.ssafy.enterprise.experience;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("integration")
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:experience_api_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
    "spring.sql.init.schema-locations=classpath:auth-pdf-test.sql,classpath:application-api-test.sql,classpath:experience-api-test.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExperienceApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Test void onlyOwnerCanReadEditAndDeleteConfirmedExperience() throws Exception {
        String owner=login("experience-owner@example.com"),other=login("experience-other@example.com");
        String body="{\"title\":\"API 조율\",\"tags\":[\"협업\"],\"situation\":\"응답 불일치\",\"action\":\"Swagger 정리\",\"result\":\"\"}";
        mvc.perform(get("/api/v1/experiences")).andExpect(status().isUnauthorized());
        String saved=mvc.perform(post("/api/v1/experiences").header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.result").value("")).andReturn().getResponse().getContentAsString();
        long id=json.readTree(saved).path("experienceId").asLong();
        String path="/api/v1/experiences/"+id;
        mvc.perform(get(path).header("Authorization",other)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/experiences?keyword=API").header("Authorization",other)).andExpect(jsonPath("$.length()").value(0));
        String changed="{\"title\":\"API 명세\",\"action\":\"명세 작성\",\"expectedVersion\":1}";
        mvc.perform(put(path).header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content(changed))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        mvc.perform(put(path).header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content(changed)).andExpect(status().isConflict());
        mvc.perform(delete(path).header("Authorization",other)).andExpect(status().isNotFound());
        mvc.perform(delete(path).header("Authorization",owner)).andExpect(status().isNoContent());
        mvc.perform(get(path).header("Authorization",owner)).andExpect(status().isNotFound());
    }
    private String login(String email) throws Exception {
        String signup=json.writeValueAsString(java.util.Map.of("email",email,"password","test-password","name","test"));
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signup)).andExpect(status().isCreated());
        String response=mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(java.util.Map.of("email",email,"password","test-password"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer "+json.readTree(response).path("accessToken").asString();
    }
}
