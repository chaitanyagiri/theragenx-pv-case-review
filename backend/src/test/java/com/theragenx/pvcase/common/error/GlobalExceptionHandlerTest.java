package com.theragenx.pvcase.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.theragenx.pvcase.common.envelope.ErrorCodes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Regression tests for H1: Spring's own dispatch exceptions (unknown route, wrong
 * method) must map to their proper 4xx statuses inside the envelope, not fall into
 * the Exception catch-all as 500 system.unexpected.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GlobalExceptionHandlerTest {

    @TestConfiguration
    static class FixtureEndpoint {
        // Nested @RestController inside a @Configuration is auto-registered as a bean.
        @RestController
        static class FixtureController {
            @GetMapping("/h1-fixture")
            String ok() {
                return "ok";
            }
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unknownRouteIs404NotFound_not500() throws Exception {
        mockMvc.perform(get("/definitely-not-a-route"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.REQUEST_NOT_FOUND))
                .andExpect(jsonPath("$.trace_id").exists());
    }

    @Test
    void unsupportedMethodOnRealRouteIs405_not500() throws Exception {
        mockMvc.perform(delete("/h1-fixture"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.REQUEST_METHOD_NOT_ALLOWED))
                .andExpect(jsonPath("$.trace_id").exists());
    }
}
