package com.theragenx.pvcase.common.envelope;

public final class ErrorCodes {

    public static final String VALIDATION_INVALID_PAYLOAD = "validation.invalid_payload";
    public static final String VALIDATION_FIELD_PATH = "validation.field_path";
    public static final String VALIDATION_MISSING_PARAM = "validation.missing_param";
    public static final String VALIDATION_TYPE_MISMATCH = "validation.type_mismatch";
    public static final String CASE_NOT_FOUND = "case.not_found";
    public static final String REQUEST_NOT_FOUND = "request.not_found";
    public static final String REQUEST_METHOD_NOT_ALLOWED = "request.method_not_allowed";
    public static final String REQUEST_UNSUPPORTED_MEDIA_TYPE = "request.unsupported_media_type";
    public static final String SYSTEM_UNEXPECTED = "system.unexpected";

    private ErrorCodes() {
    }
}
