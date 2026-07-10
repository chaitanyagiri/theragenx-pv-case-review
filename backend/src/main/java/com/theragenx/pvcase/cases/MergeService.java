package com.theragenx.pvcase.cases;

import com.theragenx.pvcase.cases.dto.CasePayload;
import com.theragenx.pvcase.cases.model.CaseRecord;
import com.theragenx.pvcase.cases.model.FieldStatus;
import com.theragenx.pvcase.cases.model.FieldValue;
import com.theragenx.pvcase.cases.model.MergedField;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Pure merge pipeline — the single code path that constructs a stored case version.
 * Baseline seed and follow-ups both run through {@link #merge}: current == null means
 * baseline (version 1, all UNCHANGED); otherwise a diff against current at version+1.
 *
 * Comparison is on {@code value} only: a follow-up's confidence/source always refresh
 * the field, but only a value difference counts as OVERRIDDEN (docs/architecture.md).
 */
@Service
public class MergeService {

    public CaseRecord merge(CaseRecord current, CasePayload incoming) {
        Objects.requireNonNull(incoming, "incoming payload must not be null");
        Objects.requireNonNull(incoming.sections(), "incoming payload must have sections");

        String caseId = current != null ? current.caseId()
                : Objects.requireNonNull(incoming.caseId(), "baseline payload must carry case_id");
        int version = current != null ? current.version() + 1 : 1;
        String classification = incoming.caseClassification() != null
                ? incoming.caseClassification()
                : current != null ? current.caseClassification() : null;
        List<String> missingFields = incoming.missingFields() != null
                ? List.copyOf(incoming.missingFields())
                : List.of();

        Map<String, Map<String, MergedField>> mergedSections = new LinkedHashMap<>();
        for (String section : unionOfKeys(
                current != null ? current.sections() : Map.of(), incoming.sections())) {
            Map<String, MergedField> stored = current != null
                    ? current.sections().getOrDefault(section, Map.of())
                    : Map.of();
            Map<String, FieldValue> followUp = incoming.sections().getOrDefault(section, Map.of());

            Map<String, MergedField> mergedFields = new LinkedHashMap<>();
            for (String field : unionOfKeys(stored, followUp)) {
                // Baseline (current == null): nothing to diff against — every field is
                // UNCHANGED, not NEW (docs/architecture.md, D3).
                mergedFields.put(field, current == null
                        ? fromFollowUp(followUp.get(field), FieldStatus.UNCHANGED, null)
                        : mergeField(stored.get(field), followUp.get(field)));
            }
            // Unmodifiable wrap (not Map.copyOf — that would drop insertion order):
            // stored records must be immutable so no consumer can mutate shared state
            // outside the repository's atomic compute discipline.
            mergedSections.put(section, Collections.unmodifiableMap(mergedFields));
        }

        return new CaseRecord(caseId, version, classification, incoming.extractedAt(),
                incoming.sourceDocument(), missingFields, Collections.unmodifiableMap(mergedSections));
    }

    private MergedField mergeField(MergedField stored, FieldValue followUp) {
        if (followUp == null) {
            // Present in the stored version, absent from the follow-up: carry forward
            // untouched — a known field is never dropped (docs/architecture.md, D1).
            return new MergedField(stored.value(), stored.confidence(), stored.source(),
                    FieldStatus.UNTOUCHED, null);
        }
        if (stored == null) {
            return fromFollowUp(followUp, FieldStatus.NEW, null);
        }
        if (Objects.equals(stored.value(), followUp.value())) {
            return fromFollowUp(followUp, FieldStatus.UNCHANGED, null);
        }
        return fromFollowUp(followUp, FieldStatus.OVERRIDDEN, stored.value());
    }

    private MergedField fromFollowUp(FieldValue followUp, FieldStatus status, String previousValue) {
        return new MergedField(followUp.value(), followUp.confidence(), followUp.source(),
                status, previousValue);
    }

    private Set<String> unionOfKeys(Map<String, ?> first, Map<String, ?> second) {
        Set<String> keys = new LinkedHashSet<>(first.keySet());
        keys.addAll(second.keySet());
        return keys;
    }
}
