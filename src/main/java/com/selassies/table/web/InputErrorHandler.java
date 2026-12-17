package com.selassies.table.web;

import com.selassies.table.controller.AvailabilityController;
import com.selassies.table.controller.ReservationHistoryController;
import com.selassies.table.controller.TableReservationController;
import com.selassies.table.web.GlobalExceptionHandler.ApiError;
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
 * Names the input at fault when a request cannot be read at all. Limited to the newer controllers
 * because the booking app already depends on the framework's error body for these on the older ones.
 */
@RestControllerAdvice(assignableTypes = {
        TableReservationController.class, ReservationHistoryController.class, AvailabilityController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InputErrorHandler {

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
            return badRequest(Map.of(cause.getPath().getFirst().getPropertyName(), "has an invalid value"));
        }
        return badRequest(Map.of("body", "is missing or is not valid JSON"));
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
