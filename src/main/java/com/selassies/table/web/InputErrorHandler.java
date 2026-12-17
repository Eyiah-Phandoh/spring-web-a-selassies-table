package com.selassies.table.web;

import com.selassies.table.web.GlobalExceptionHandler.ApiError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Names the input at fault when a request cannot be read at all, for controllers marked with
 * {@link ReportsInputErrors}.
 */
@RestControllerAdvice(annotations = ReportsInputErrors.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InputErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(InputErrorHandler.class);

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiError> missingHeader(MissingRequestHeaderException ex) {
        return badRequest(Map.of(ex.getHeaderName(), "is required"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> wrongType(MethodArgumentTypeMismatchException ex) {
        return badRequest(Map.of(ex.getName(), "has an invalid value"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> unreadableBody(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof JacksonException cause && !cause.getPath().isEmpty()) {
            String field = cause.getPath().getFirst().getPropertyName();
            logUnreadable(field, cause);
            return badRequest(Map.of(field, "has an invalid value"));
        }
        logUnreadable("-", ex.getCause() != null ? ex.getCause() : ex);
        return badRequest(Map.of("body", "is missing or is not valid JSON"));
    }

    /** Leaves out the parser's message, because it quotes what the client sent. */
    private static void logUnreadable(String field, Throwable cause) {
        log.debug("unreadable_body field={} exception={}", field, cause.getClass().getSimpleName());
    }

    /** Spring raises this instead of MethodArgumentNotValidException once a header is validated too. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> invalid(HandlerMethodValidationException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> result.getResolvableErrors().forEach(error ->
                fields.put(error instanceof FieldError field ? field.getField() : inputName(result.getMethodParameter()),
                        error.getDefaultMessage())));
        return badRequest(fields);
    }

    private static String inputName(MethodParameter parameter) {
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        return header != null ? header.value() : parameter.getParameterName();
    }

    private static ResponseEntity<ApiError> badRequest(Map<String, String> fields) {
        return GlobalExceptionHandler.build(HttpStatus.BAD_REQUEST, "Invalid request", fields);
    }
}
