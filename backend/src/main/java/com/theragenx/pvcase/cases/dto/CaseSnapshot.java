package com.theragenx.pvcase.cases.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * Inbound shape for PUT /cases/{id}: a full annotated case as produced by
 * GET /cases/{id} (i.e. what ops backup files contain). Stored verbatim —
 * including version — because a restore reinstates a snapshot (D5/D6).
 */
public record CaseSnapshot(
        String caseId,
        @NotNull(message = "'version' is required") Integer version,
        String caseClassification,
        String extractedAt,
        String sourceDocument,
        List<@NotNull(message = "missing_fields entries must not be null") String> missingFields,
        @NotNull(message = "'sections' is required")
        Map<String, @NotNull(message = "section must be an object, not null")
                Map<String, @Valid @NotNull(message = "field must be an object, not null")
                        SnapshotField>> sections) {
}
