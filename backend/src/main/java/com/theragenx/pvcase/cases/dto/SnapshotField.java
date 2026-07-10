package com.theragenx.pvcase.cases.dto;

import com.theragenx.pvcase.cases.model.FieldStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Inbound field shape for PUT restore — the annotated form a backup contains.
 * Unlike follow-up fields, status is required: a stored field always has one.
 */
public record SnapshotField(
        @NotNull(message = "'value' is required") String value,
        Double confidence,
        String source,
        @NotNull(message = "'status' is required") FieldStatus status,
        String previousValue) {
}
