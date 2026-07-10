package com.theragenx.pvcase.queries;

import com.theragenx.pvcase.common.envelope.ApiResponse;
import com.theragenx.pvcase.queries.dto.QueryListResponse;
import com.theragenx.pvcase.queries.dto.QueryRequest;
import com.theragenx.pvcase.queries.model.ReviewQuery;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/queries")
public class QueryController {

    private final QueryService queryService;

    public QueryController(QueryService queryService) {
        this.queryService = queryService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReviewQuery> create(@Valid @RequestBody QueryRequest request) {
        return ApiResponse.ok(queryService.create(request));
    }

    @GetMapping
    public ApiResponse<QueryListResponse> list(@RequestParam String caseId) {
        return ApiResponse.ok(new QueryListResponse(caseId, queryService.listForCase(caseId)));
    }
}
