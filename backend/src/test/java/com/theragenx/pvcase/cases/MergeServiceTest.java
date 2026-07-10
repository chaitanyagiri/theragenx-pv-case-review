package com.theragenx.pvcase.cases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.theragenx.pvcase.cases.dto.CasePayload;
import com.theragenx.pvcase.cases.model.CaseRecord;
import com.theragenx.pvcase.cases.model.FieldStatus;
import com.theragenx.pvcase.cases.model.FieldValue;
import com.theragenx.pvcase.cases.model.MergedField;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MergeServiceTest {

    private final MergeService mergeService = new MergeService();

    private static final String CASE_ID = "PV-TEST-0001";
    private static final String PATIENT = "patient";
    private static final String AGE = "age";

    private CasePayload payload(Map<String, Map<String, FieldValue>> sections) {
        return new CasePayload(CASE_ID, null, "non-significant", "2026-04-08T09:14:00Z",
                "initial.pdf", null, sections);
    }

    private CaseRecord storedBaseline() {
        // v1 with patient.age=62 (conf 0.91) and patient.sex=Male
        return mergeService.merge(null, payload(Map.of(PATIENT, Map.of(
                AGE, new FieldValue("62", 0.91, "p.2 §1"),
                "sex", new FieldValue("Male", 0.99, "p.2 §1")))));
    }

    private CasePayload followUp(Map<String, Map<String, FieldValue>> sections,
                                 List<String> missingFields) {
        return new CasePayload(CASE_ID, 99, "significant", "2026-04-15T11:30:00Z",
                "followup.pdf", missingFields, sections);
    }

    @Test
    void differentValueIsOverriddenAndKeepsPreviousValue() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of(AGE, new FieldValue("63", 0.94, "p.2 §2"))), null));

        MergedField age = merged.sections().get(PATIENT).get(AGE);
        assertEquals(FieldStatus.OVERRIDDEN, age.status());
        assertEquals("63", age.value());
        assertEquals("62", age.previousValue());
        assertEquals(0.94, age.confidence(), "follow-up confidence must win");
        assertEquals("p.2 §2", age.source(), "follow-up source must win");
    }

    @Test
    void sameValueWithDriftedConfidenceIsUnchangedAndRefreshesConfidence() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of(AGE, new FieldValue("62", 0.97, "p.3 §1"))), null));

        MergedField age = merged.sections().get(PATIENT).get(AGE);
        assertEquals(FieldStatus.UNCHANGED, age.status(), "value equality, not object equality");
        assertEquals(0.97, age.confidence(), "confidence must refresh from the follow-up");
        assertNull(age.previousValue(), "previous_value only accompanies OVERRIDDEN");
    }

    @Test
    void fieldOnlyInFollowUpIsNew() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of("weight_kg", new FieldValue("78", 0.85, "p.3 §2"))), null));

        assertEquals(FieldStatus.NEW, merged.sections().get(PATIENT).get("weight_kg").status());
    }

    @Test
    void fieldAbsentFromFollowUpIsCarriedForwardUntouched() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of(AGE, new FieldValue("62", 0.91, "p.2 §1"))), null));

        MergedField sex = merged.sections().get(PATIENT).get("sex");
        assertEquals(FieldStatus.UNTOUCHED, sex.status());
        assertEquals("Male", sex.value(), "a known field is never dropped");
        assertEquals(0.99, sex.confidence(), "stored confidence preserved — no follow-up data");
        assertEquals("p.2 §1", sex.source());
    }

    @Test
    void entirelyNewSectionHasAllFieldsNew() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of("lab_results", Map.of("ck_level", new FieldValue("890 U/L", 0.88, "p.6 §1"))),
                null));

        assertEquals(FieldStatus.NEW, merged.sections().get("lab_results").get("ck_level").status());
        assertEquals(FieldStatus.UNTOUCHED, merged.sections().get(PATIENT).get(AGE).status(),
                "existing sections untouched by a follow-up that omits them");
    }

    @Test
    void baselineSeedIsVersionOneAllUnchanged() {
        CaseRecord baseline = storedBaseline();

        assertEquals(1, baseline.version());
        assertEquals(CASE_ID, baseline.caseId());
        assertTrue(baseline.sections().get(PATIENT).values().stream()
                        .allMatch(f -> f.status() == FieldStatus.UNCHANGED),
                "baseline has nothing to diff against — all fields UNCHANGED, not NEW");
        assertTrue(baseline.missingFields().isEmpty(), "absent missing_fields becomes []");
    }

    @Test
    void missingFieldsAreSurfacedVerbatimNotComputed() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of(AGE, new FieldValue("62", 0.91, "p.2 §1"))),
                List.of("patient.weight_kg")));

        assertEquals(List.of("patient.weight_kg"), merged.missingFields(),
                "the AI's self-declared list passes through verbatim");
    }

    @Test
    void classificationFromFollowUpOverridesStored() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of(AGE, new FieldValue("62", 0.91, "p.2 §1"))), null));

        assertEquals("significant", merged.caseClassification(),
                "follow-up carries a classification: newest extraction wins");
    }

    @Test
    void classificationCarriesForwardWhenFollowUpOmitsIt() {
        CasePayload withoutClassification = new CasePayload(CASE_ID, null, null,
                "2026-04-15T11:30:00Z", "followup.pdf", null,
                Map.of(PATIENT, Map.of(AGE, new FieldValue("62", 0.91, "p.2 §1"))));

        CaseRecord merged = mergeService.merge(storedBaseline(), withoutClassification);

        assertEquals("non-significant", merged.caseClassification(),
                "omitted classification must carry forward, not become null");
    }

    @Test
    void mergedRecordSectionsAreImmutable() {
        CaseRecord merged = storedBaseline();

        org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
                () -> merged.sections().get(PATIENT).put(AGE, null),
                "stored records must not be mutable outside the repository");
    }

    @Test
    void versionIsServerAssignedIgnoringPayloadClaim() {
        CaseRecord merged = mergeService.merge(storedBaseline(), followUp(
                Map.of(PATIENT, Map.of(AGE, new FieldValue("62", 0.91, "p.2 §1"))), null));

        assertEquals(2, merged.version(), "stored version + 1, not the payload's claimed 99");
    }
}
