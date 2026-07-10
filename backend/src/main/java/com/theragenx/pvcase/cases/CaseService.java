package com.theragenx.pvcase.cases;

import com.theragenx.pvcase.cases.dto.CasePayload;
import com.theragenx.pvcase.cases.dto.CaseSnapshot;
import com.theragenx.pvcase.cases.dto.CaseSummary;
import com.theragenx.pvcase.cases.dto.SnapshotField;
import com.theragenx.pvcase.cases.model.CaseRecord;
import com.theragenx.pvcase.cases.model.MergedField;
import com.theragenx.pvcase.common.envelope.ErrorCodes;
import com.theragenx.pvcase.common.error.DomainValidationException;
import com.theragenx.pvcase.common.error.NotFoundException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Public surface of the cases slice — other slices (queries) go through this,
 * never through the repository directly.
 */
@Service
public class CaseService {

    private final CaseRepository caseRepository;
    private final MergeService mergeService;

    public CaseService(CaseRepository caseRepository, MergeService mergeService) {
        this.caseRepository = caseRepository;
        this.mergeService = mergeService;
    }

    public CaseRecord getCase(String caseId) {
        return caseRepository.findCurrent(caseId)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.CASE_NOT_FOUND,
                        "Case " + caseId + " not found"));
    }

    /**
     * Seam for other slices: true iff section.field exists on the case's current
     * version. Throws NotFoundException if the case itself is unknown. Keeps the
     * nested-map shape of a case private to this slice.
     */
    public boolean fieldExists(String caseId, String section, String field) {
        Map<String, MergedField> fields = getCase(caseId).sections().get(section);
        return fields != null && fields.containsKey(field);
    }

    public List<CaseSummary> listCases() {
        return caseRepository.findAllCurrent().stream()
                .map(c -> new CaseSummary(c.caseId(), c.version(), c.caseClassification()))
                .toList();
    }

    /** Baseline seed (bootstrap). Fails loud if the case already exists. */
    public CaseRecord seed(CasePayload payload) {
        return caseRepository.appendVersion(payload.caseId(), current -> {
            if (current != null) {
                throw new IllegalStateException("Case " + payload.caseId() + " already seeded");
            }
            return mergeService.merge(null, payload);
        });
    }

    /** Merge a follow-up onto the current version; the merged result becomes current. */
    public CaseRecord applyFollowUp(String caseId, CasePayload payload) {
        requireMatchingCaseId(caseId, payload.caseId());
        return caseRepository.appendVersion(caseId, current -> {
            if (current == null) {
                throw new NotFoundException(ErrorCodes.CASE_NOT_FOUND,
                        "Case " + caseId + " not found");
            }
            return mergeService.merge(current, payload);
        });
    }

    /** PUT restore: store the snapshot verbatim (version included), resetting history. */
    public CaseRecord restore(String caseId, CaseSnapshot snapshot) {
        requireMatchingCaseId(caseId, snapshot.caseId());
        return caseRepository.replace(caseId, toRecord(caseId, snapshot));
    }

    private void requireMatchingCaseId(String pathId, String bodyId) {
        if (bodyId != null && !bodyId.equals(pathId)) {
            throw new DomainValidationException(ErrorCodes.VALIDATION_INVALID_PAYLOAD,
                    "case_id in body ('" + bodyId + "') does not match path ('" + pathId + "')");
        }
    }

    private CaseRecord toRecord(String caseId, CaseSnapshot snapshot) {
        Map<String, Map<String, MergedField>> sections = new LinkedHashMap<>();
        snapshot.sections().forEach((sectionName, fields) -> {
            Map<String, MergedField> mergedFields = new LinkedHashMap<>();
            fields.forEach((fieldName, f) -> mergedFields.put(fieldName,
                    new MergedField(f.value(), f.confidence(), f.source(), f.status(),
                            f.previousValue())));
            sections.put(sectionName, Collections.unmodifiableMap(mergedFields));
        });
        List<String> missingFields = snapshot.missingFields() != null
                ? List.copyOf(snapshot.missingFields())
                : List.of();
        return new CaseRecord(caseId, snapshot.version(), snapshot.caseClassification(),
                snapshot.extractedAt(), snapshot.sourceDocument(), missingFields,
                Collections.unmodifiableMap(sections));
    }
}
