package com.selassies.table.exception;

/** A well-formed request that cannot be carried out against this table or idempotency key. */
public class UnprocessableRequestException extends RuntimeException {
    private final String field;

    public UnprocessableRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() { return field; }
}
