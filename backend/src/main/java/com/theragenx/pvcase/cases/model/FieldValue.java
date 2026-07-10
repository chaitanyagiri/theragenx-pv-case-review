package com.theragenx.pvcase.cases.model;

import jakarta.validation.constraints.NotNull;

/**
 * Inbound field shape: what the AI extraction produces per field.
 * confidence/source are tolerated as null (tolerant reader); value is required.
 */
public record FieldValue(
        @NotNull(message = "'value' is required") String value,
        Double confidence,
        String source) {
}
