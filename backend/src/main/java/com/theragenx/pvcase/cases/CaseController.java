package com.theragenx.pvcase.cases;

import com.theragenx.pvcase.cases.dto.CaseListResponse;
import com.theragenx.pvcase.cases.dto.CasePayload;
import com.theragenx.pvcase.cases.dto.CaseSnapshot;
import com.theragenx.pvcase.cases.model.CaseRecord;
import com.theragenx.pvcase.common.envelope.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/cases")
public class CaseController {

    private final CaseService caseService;

    public CaseController(CaseService caseService) {
        this.caseService = caseService;
    }

    @GetMapping
    public ApiResponse<CaseListResponse> listCases() {
        return ApiResponse.ok(new CaseListResponse(caseService.listCases()));
    }

    @GetMapping("/{caseId}")
    public ApiResponse<CaseRecord> getCase(@PathVariable String caseId) {
        return ApiResponse.ok(caseService.getCase(caseId));
    }

    @PostMapping("/{caseId}/follow-ups")
    public ApiResponse<CaseRecord> applyFollowUp(@PathVariable String caseId,
                                                 @Valid @RequestBody CasePayload payload) {
        return ApiResponse.ok(caseService.applyFollowUp(caseId, payload));
    }

    @PutMapping("/{caseId}")
    public ApiResponse<CaseRecord> restore(@PathVariable String caseId,
                                           @Valid @RequestBody CaseSnapshot snapshot) {
        return ApiResponse.ok(caseService.restore(caseId, snapshot));
    }
}
