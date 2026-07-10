package com.theragenx.pvcase.queries.dto;

import jakarta.validation.constraints.NotBlank;

public record QueryRequest(
        @NotBlank(message = "'case_id' is required") String caseId,
        @NotBlank(message = "'field_path' is required") String fieldPath,
        @NotBlank(message = "'question' is required") String question) {
}
