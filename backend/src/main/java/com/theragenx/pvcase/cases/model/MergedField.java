package com.theragenx.pvcase.cases.model;

/**
 * Stored/outgoing field shape: the merge outcome for one field.
 * previousValue is non-null only when status == OVERRIDDEN.
 */
public record MergedField(
        String value,
        Double confidence,
        String source,
        FieldStatus status,
        String previousValue) {
}
