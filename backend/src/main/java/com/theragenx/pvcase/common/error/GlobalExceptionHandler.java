package com.theragenx.pvcase.common.error;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.theragenx.pvcase.common.envelope.ApiResponse;
import com.theragenx.pvcase.common.envelope.ErrorCodes;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> notFound(NotFoundException ex) {
        return respond(HttpStatus.NOT_FOUND, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(DomainValidationException.class)
    public ResponseEntity<ApiResponse<Void>> domainValidation(DomainValidationException ex) {
        return respond(HttpStatus.BAD_REQUEST, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> beanValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return respond(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_INVALID_PAYLOAD, message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> unreadableBody(HttpMessageNotReadableException ex) {
        log.warn("Malformed request body: {}", ex.getMostSpecificCause().getMessage());
        String message = "Malformed JSON request body";
        // Name the exact path when Jackson rejected a value (e.g. a bad enum status),
        // per the validation convention — a bare "malformed" hides which field failed.
        if (ex.getMostSpecificCause() instanceof InvalidFormatException invalidFormat) {
            message = "Invalid value '" + invalidFormat.getValue() + "' at '"
                    + jsonPathOf(invalidFormat) + "'";
        }
        return respond(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_INVALID_PAYLOAD, message);
    }

    private String jsonPathOf(InvalidFormatException ex) {
        return ex.getPath().stream()
                .map(ref -> ref.getFieldName() != null ? ref.getFieldName()
                        : "[" + ref.getIndex() + "]")
                .collect(Collectors.joining("."));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> missingParam(MissingServletRequestParameterException ex) {
        return respond(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_MISSING_PARAM,
                "Missing required parameter: " + ex.getParameterName());
    }

    // Spring's own dispatch exceptions must be mapped explicitly — the Exception
    // catch-all below runs before Spring's default resolver and would turn these
    // client errors into 500s.

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> noRoute(NoResourceFoundException ex) {
        return respond(HttpStatus.NOT_FOUND, ErrorCodes.REQUEST_NOT_FOUND,
                "No such path: /" + ex.getResourcePath());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> methodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return respond(HttpStatus.METHOD_NOT_ALLOWED, ErrorCodes.REQUEST_METHOD_NOT_ALLOWED,
                "Method " + ex.getMethod() + " not supported on this path");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> unsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCodes.REQUEST_UNSUPPORTED_MEDIA_TYPE,
                "Unsupported content type: " + ex.getContentType());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> typeMismatch(MethodArgumentTypeMismatchException ex) {
        return respond(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_TYPE_MISMATCH,
                "Parameter '" + ex.getName() + "' has an invalid value");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> unexpected(Exception ex) {
        // Stacktrace goes to the log with the trace_id; the client gets a generic message.
        log.error("Unexpected error", ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.SYSTEM_UNEXPECTED,
                "Unexpected error, see server logs");
    }

    private ResponseEntity<ApiResponse<Void>> respond(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(ApiResponse.error(code, message));
    }
}
