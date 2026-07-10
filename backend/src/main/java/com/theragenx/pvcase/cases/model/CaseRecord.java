package com.theragenx.pvcase.cases.model;

import java.util.List;
import java.util.Map;

/**
 * A stored version of a case. Section names are opaque data keys — the merge never
 * branches on them, which is what keeps it generic for unseen follow-up payloads
 * (including entirely new sections).
 */
public record CaseRecord(
        String caseId,
        int version,
        String caseClassification,
        String extractedAt,
        String sourceDocument,
        List<String> missingFields,
        Map<String, Map<String, MergedField>> sections) {
}
