package com.theragenx.pvcase.queries;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.theragenx.pvcase.common.envelope.ErrorCodes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = ClassMode.AFTER_EACH_TEST_METHOD)
class QueryControllerTest {

    private static final String BOOTSTRAPPED_CASE = "PV-2026-0451";

    @Autowired
    private MockMvc mockMvc;

    private String queryJson(String caseId, String fieldPath) {
        return """
                {"case_id": "%s", "field_path": "%s", "question": "Please confirm against source."}
                """.formatted(caseId, fieldPath);
    }

    @Test
    void createQueryReturns201OpenWithGeneratedId() throws Exception {
        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                        .content(queryJson(BOOTSTRAPPED_CASE, "adverse_event.onset_date")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.query_id").value("Q-0001"))
                .andExpect(jsonPath("$.data.field_path").value("adverse_event.onset_date"))
                .andExpect(jsonPath("$.data.status").value("open"))
                .andExpect(jsonPath("$.data.created_at").exists())
                .andExpect(jsonPath("$.trace_id").exists());
    }

    @Test
    void createQueryOnUnknownCaseIs404() throws Exception {
        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                        .content(queryJson("PV-9999-0000", "patient.age")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.CASE_NOT_FOUND));
    }

    @Test
    void malformedFieldPathVariantsAreAll400() throws Exception {
        // "patient." specifically guards the split(_, -1) limit: without it the
        // trailing empty segment is swallowed and the path looks single-segment-valid
        for (String malformed : java.util.List.of("patient", "patient.", ".age", "a.b.c")) {
            mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                            .content(queryJson(BOOTSTRAPPED_CASE, malformed)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_FIELD_PATH));
        }
    }

    @Test
    void queriesAreIsolatedPerCase() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/cases/PV-OTHER").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 1, "sections": {"patient": {
                                  "age": {"value": "50", "status": "unchanged"}}}}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                        .content(queryJson(BOOTSTRAPPED_CASE, "patient.age")))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/queries").param("caseId", "PV-OTHER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.queries").isEmpty());
        mockMvc.perform(get("/queries").param("caseId", BOOTSTRAPPED_CASE))
                .andExpect(jsonPath("$.data.queries.length()").value(1));
    }

    @Test
    void nonexistentFieldPathIs400() throws Exception {
        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                        .content(queryJson(BOOTSTRAPPED_CASE, "patient.blood_type")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_FIELD_PATH));
    }

    @Test
    void blankQuestionIs400() throws Exception {
        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"case_id\": \"" + BOOTSTRAPPED_CASE
                                + "\", \"field_path\": \"patient.age\", \"question\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_INVALID_PAYLOAD))
                .andExpect(jsonPath("$.error.message").value(
                        org.hamcrest.Matchers.containsString("question")));
    }

    @Test
    void listReturnsCreatedQueriesForTheCase() throws Exception {
        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                .content(queryJson(BOOTSTRAPPED_CASE, "patient.age"))).andExpect(status().isCreated());
        mockMvc.perform(post("/queries").contentType(MediaType.APPLICATION_JSON)
                .content(queryJson(BOOTSTRAPPED_CASE, "patient.sex"))).andExpect(status().isCreated());

        mockMvc.perform(get("/queries").param("caseId", BOOTSTRAPPED_CASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.case_id").value(BOOTSTRAPPED_CASE))
                .andExpect(jsonPath("$.data.queries.length()").value(2))
                .andExpect(jsonPath("$.data.queries[1].field_path").value("patient.sex"));
    }

    @Test
    void listForCaseWithNoQueriesIs200EmptyNot404() throws Exception {
        mockMvc.perform(get("/queries").param("caseId", BOOTSTRAPPED_CASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.queries").isEmpty());
    }

    @Test
    void listWithoutCaseIdParamIs400MissingParam() throws Exception {
        mockMvc.perform(get("/queries"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_MISSING_PARAM));
    }

    @Test
    void listForUnknownCaseIs404() throws Exception {
        mockMvc.perform(get("/queries").param("caseId", "PV-9999-0000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.CASE_NOT_FOUND));
    }
}
