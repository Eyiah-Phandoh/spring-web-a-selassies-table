package com.selassies.table.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.InvalidRequestException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.ReservationCancelledException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.exception.UnprocessableRequestException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** The code is left out when there is none, so the older routes' 400 and 404 bodies have not changed. */
    public record ApiError(Instant timestamp, int status, String error,
                           @JsonInclude(JsonInclude.Include.NON_NULL)
                           @Schema(description = "Present on `409` and `422`. Decide what to do from this, not from the message.")
                           ErrorCode code,
                           String message, Map<String, String> fields) {}

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(NotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(TableTakenException.class)
    public ResponseEntity<ApiError> tableTaken(TableTakenException ex, HttpServletRequest request) {
        return refuse(request, HttpStatus.CONFLICT, ErrorCode.TABLE_TAKEN, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(ReservationCancelledException.class)
    public ResponseEntity<ApiError> cancelled(ReservationCancelledException ex, HttpServletRequest request) {
        return refuse(request, HttpStatus.CONFLICT, ErrorCode.BOOKING_CANCELLED, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalid(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(f -> fields.put(f.getField(), f.getDefaultMessage()));
        return build(HttpStatus.BAD_REQUEST, "Invalid request", fields);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ApiError> invalid(InvalidRequestException ex) {
        return build(HttpStatus.BAD_REQUEST, "Invalid request", Map.of(ex.getField(), ex.getMessage()));
    }

    @ExceptionHandler(UnprocessableRequestException.class)
    public ResponseEntity<ApiError> unprocessable(UnprocessableRequestException ex, HttpServletRequest request) {
        return refuse(request, HttpStatus.UNPROCESSABLE_CONTENT, ex.getCode(), ex.getField() + " " + ex.getMessage(),
                Map.of(ex.getField(), ex.getMessage()));
    }

    /** Logged at info because a refusal is normal business. The message is ours and holds no guest details. */
    private static ResponseEntity<ApiError> refuse(HttpServletRequest request, HttpStatus status, ErrorCode code,
                                                   String message, Map<String, String> fields) {
        log.info("request_refused status={} code={} method={} path={} reason=\"{}\"",
                status.value(), code, request.getMethod(), request.getRequestURI(), message);
        return buildWithCode(status, code, message, fields);
    }

    static ResponseEntity<ApiError> build(HttpStatus status, String message, Map<String, String> fields) {
        return buildWithCode(status, null, message, fields);
    }

    private static ResponseEntity<ApiError> buildWithCode(HttpStatus status, ErrorCode code, String message,
                                                          Map<String, String> fields) {
        return ResponseEntity.status(status)
                .body(new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), code, message, fields));
    }
}
