package com.selassies.table.exception;

/** A well-formed request that cannot be carried out against this table or idempotency key. */
public class UnprocessableRequestException extends RuntimeException {
    private final ErrorCode code;
    private final String field;

    public UnprocessableRequestException(ErrorCode code, String field, String message) {
        super(message);
        this.code = code;
        this.field = field;
    }

    public ErrorCode getCode() { return code; }

    public String getField() { return field; }
}
