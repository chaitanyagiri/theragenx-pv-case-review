package com.theragenx.pvcase.cases.dto;

import com.theragenx.pvcase.cases.model.FieldValue;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * Inbound case shape — both the bootstrap file and follow-up POSTs.
 * Unknown JSON keys are ignored globally (tolerant reader); the structure we
 * depend on is validated here. `version` is informational: the server assigns
 * versions (see docs/architecture.md).
 */
public record CasePayload(
        String caseId,
        Integer version,
        String caseClassification,
        String extractedAt,
        String sourceDocument,
        List<@NotNull(message = "missing_fields entries must not be null") String> missingFields,
        @NotNull(message = "'sections' is required")
        Map<String, @NotNull(message = "section must be an object, not null")
                Map<String, @Valid @NotNull(message = "field must be an object, not null")
                        FieldValue>> sections) {
}
