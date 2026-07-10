package com.theragenx.pvcase.common.envelope;

import com.theragenx.pvcase.common.trace.TraceConstants;
import org.slf4j.MDC;

public record ApiResponse<T>(boolean success, T data, ErrorBody error, String traceId) {

    public record ErrorBody(String code, String message) {
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, currentTraceId());
    }

    public static ApiResponse<Void> error(String code, String message) {
        return new ApiResponse<>(false, null, new ErrorBody(code, message), currentTraceId());
    }

    private static String currentTraceId() {
        return MDC.get(TraceConstants.MDC_TRACE_ID);
    }
}
