package com.theragenx.pvcase.queries;

import com.theragenx.pvcase.cases.CaseService;
import com.theragenx.pvcase.common.envelope.ErrorCodes;
import com.theragenx.pvcase.common.error.DomainValidationException;
import com.theragenx.pvcase.queries.dto.QueryRequest;
import com.theragenx.pvcase.queries.model.QueryStatus;
import com.theragenx.pvcase.queries.model.ReviewQuery;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Reviewer queries pinned to a specific field. Case existence and field resolution
 * go through CaseService — the sanctioned seam into the cases slice; the internal
 * shape of a case never leaks in here.
 */
@Service
public class QueryService {

    private static final String FIELD_PATH_SEPARATOR = "\\.";

    private final QueryRepository queryRepository;
    private final CaseService caseService;

    public QueryService(QueryRepository queryRepository, CaseService caseService) {
        this.queryRepository = queryRepository;
        this.caseService = caseService;
    }

    public ReviewQuery create(QueryRequest request) {
        String[] parts = parseFieldPath(request.fieldPath());
        // fieldExists 404s on an unknown case; false means the case is real but the
        // field isn't → 400
        if (!caseService.fieldExists(request.caseId(), parts[0], parts[1])) {
            throw new DomainValidationException(ErrorCodes.VALIDATION_FIELD_PATH,
                    "field_path '" + request.fieldPath() + "' does not exist on case "
                            + request.caseId());
        }
        ReviewQuery query = new ReviewQuery(queryRepository.nextId(), request.caseId(),
                request.fieldPath(), request.question(), QueryStatus.OPEN,
                Instant.now().toString());
        return queryRepository.append(query);
    }

    public List<ReviewQuery> listForCase(String caseId) {
        caseService.getCase(caseId); // 404 if unknown; a case with no queries is a 200 []
        return queryRepository.findByCase(caseId);
    }

    private String[] parseFieldPath(String fieldPath) {
        // limit -1 keeps trailing empty segments so "patient." is rejected, not
        // silently collapsed to a valid-looking single segment
        String[] parts = fieldPath.split(FIELD_PATH_SEPARATOR, -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new DomainValidationException(ErrorCodes.VALIDATION_FIELD_PATH,
                    "field_path must be 'section.field', got '" + fieldPath + "'");
        }
        return parts;
    }
}
