package com.theragenx.pvcase.queries.model;

public record ReviewQuery(
        String queryId,
        String caseId,
        String fieldPath,
        String question,
        QueryStatus status,
        String createdAt) {
}
