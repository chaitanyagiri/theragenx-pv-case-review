package com.theragenx.pvcase.queries.dto;

import com.theragenx.pvcase.queries.model.ReviewQuery;
import java.util.List;

public record QueryListResponse(String caseId, List<ReviewQuery> queries) {
}
