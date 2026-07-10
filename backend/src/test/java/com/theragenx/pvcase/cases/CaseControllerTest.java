package com.theragenx.pvcase.cases;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/**
 * End-to-end HTTP behavior against the bootstrapped case. Context is rebuilt after
 * each test because follow-ups/restores mutate the shared in-memory store.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = ClassMode.AFTER_EACH_TEST_METHOD)
class CaseControllerTest {

    private static final String BOOTSTRAPPED_CASE = "PV-2026-0451";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void bootstrappedCaseIsServedWithBaselineAnnotations() throws Exception {
        mockMvc.perform(get("/cases/" + BOOTSTRAPPED_CASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.case_id").value(BOOTSTRAPPED_CASE))
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.sections.patient.age.value").value("62"))
                .andExpect(jsonPath("$.data.sections.patient.age.status").value("unchanged"))
                .andExpect(jsonPath("$.data.missing_fields").isEmpty())
                .andExpect(jsonPath("$.trace_id").exists());
    }

    @Test
    void unknownCaseIs404WithCaseNotFoundCode() throws Exception {
        mockMvc.perform(get("/cases/PV-9999-0000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.CASE_NOT_FOUND));
    }

    @Test
    void followUpMergesOntoStoredVersionWithDiffAnnotations() throws Exception {
        String followUp = """
                {
                  "case_id": "PV-2026-0451",
                  "case_classification": "significant",
                  "missing_fields": ["patient.weight_kg"],
                  "sections": {
                    "patient": {
                      "age": { "value": "63", "confidence": 0.94, "source": "p.2 §1" }
                    }
                  }
                }
                """;

        mockMvc.perform(post("/cases/" + BOOTSTRAPPED_CASE + "/follow-ups")
                        .contentType(MediaType.APPLICATION_JSON).content(followUp))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.case_classification").value("significant"))
                .andExpect(jsonPath("$.data.sections.patient.age.status").value("overridden"))
                .andExpect(jsonPath("$.data.sections.patient.age.previous_value").value("62"))
                .andExpect(jsonPath("$.data.sections.patient.sex.status").value("untouched"))
                .andExpect(jsonPath("$.data.sections.patient.sex.value").value("Male"))
                .andExpect(jsonPath("$.data.missing_fields[0]").value("patient.weight_kg"));

        // GET after POST returns the same merged state — the merge became current
        mockMvc.perform(get("/cases/" + BOOTSTRAPPED_CASE))
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.sections.patient.age.previous_value").value("62"));
    }

    @Test
    void followUpOnUnknownCaseIs404() throws Exception {
        mockMvc.perform(post("/cases/PV-9999-0000/follow-ups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sections\": {}}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.CASE_NOT_FOUND));
    }

    @Test
    void followUpWithoutSectionsIs400NamingTheField() throws Exception {
        mockMvc.perform(post("/cases/" + BOOTSTRAPPED_CASE + "/follow-ups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"case_classification\": \"significant\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_INVALID_PAYLOAD))
                .andExpect(jsonPath("$.error.message").value(
                        org.hamcrest.Matchers.containsString("sections")));
    }

    @Test
    void followUpWithNullSectionIs400Not500() throws Exception {
        mockMvc.perform(post("/cases/" + BOOTSTRAPPED_CASE + "/follow-ups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sections\": {\"patient\": null}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_INVALID_PAYLOAD));
    }

    @Test
    void followUpWithMismatchedBodyCaseIdIs400() throws Exception {
        mockMvc.perform(post("/cases/" + BOOTSTRAPPED_CASE + "/follow-ups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"case_id\": \"PV-0000-0000\", \"sections\": {}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_INVALID_PAYLOAD));
    }

    @Test
    void putWithInvalidStatusEnumIs400NamingThePath() throws Exception {
        String badStatus = """
                {
                  "version": 1,
                  "sections": {
                    "patient": {
                      "age": { "value": "63", "status": "bogus" }
                    }
                  }
                }
                """;

        mockMvc.perform(put("/cases/PV-X").contentType(MediaType.APPLICATION_JSON).content(badStatus))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_INVALID_PAYLOAD))
                .andExpect(jsonPath("$.error.message").value(
                        org.hamcrest.Matchers.containsString("sections.patient.age.status")));
    }

    @Test
    void putWithMismatchedBodyCaseIdIs400() throws Exception {
        mockMvc.perform(put("/cases/PV-X").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"case_id\": \"PV-Y\", \"version\": 1, \"sections\": {}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_INVALID_PAYLOAD));
    }

    @Test
    void putWithoutVersionIs400NamingTheField() throws Exception {
        mockMvc.perform(put("/cases/PV-X").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sections\": {}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(
                        org.hamcrest.Matchers.containsString("version")));
    }

    @Test
    void putWithoutMissingFieldsDefaultsToEmptyList() throws Exception {
        mockMvc.perform(put("/cases/PV-X").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 1, \"sections\": {}}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/cases/PV-X"))
                .andExpect(jsonPath("$.data.missing_fields").isArray())
                .andExpect(jsonPath("$.data.missing_fields").isEmpty());
    }

    @Test
    void putRestoresSnapshotVerbatimAndIsIdempotent() throws Exception {
        String snapshot = """
                {
                  "case_id": "PV-RESTORED-1",
                  "version": 7,
                  "case_classification": "significant",
                  "missing_fields": [],
                  "sections": {
                    "patient": {
                      "age": { "value": "63", "confidence": 0.94, "source": "p.2 §1",
                               "status": "overridden", "previous_value": "62" }
                    }
                  }
                }
                """;

        for (int i = 0; i < 2; i++) { // twice: idempotency
            mockMvc.perform(put("/cases/PV-RESTORED-1")
                            .contentType(MediaType.APPLICATION_JSON).content(snapshot))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(7));
        }

        mockMvc.perform(get("/cases/PV-RESTORED-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(7))
                .andExpect(jsonPath("$.data.sections.patient.age.status").value("overridden"))
                .andExpect(jsonPath("$.data.sections.patient.age.previous_value").value("62"));

        // and the restored case shows up in the list next to the bootstrapped one
        mockMvc.perform(get("/cases"))
                .andExpect(jsonPath("$.data.cases.length()").value(2));
    }
}
