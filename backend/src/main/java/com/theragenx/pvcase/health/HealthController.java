package com.theragenx.pvcase.health;

import com.theragenx.pvcase.cases.CaseService;
import com.theragenx.pvcase.common.envelope.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Liveness for the Docker HEALTHCHECK and run.sh start-wait. cases_loaded > 0 also
 * proves the bootstrap ran — the runbook's first check on a failed startup.
 */
@RestController
public class HealthController {

    private static final String STATUS_UP = "UP";

    private final CaseService caseService;

    public HealthController(CaseService caseService) {
        this.caseService = caseService;
    }

    public record HealthStatus(String status, int casesLoaded) {
    }

    @GetMapping("/health")
    public ApiResponse<HealthStatus> health() {
        return ApiResponse.ok(new HealthStatus(STATUS_UP, caseService.listCases().size()));
    }
}
