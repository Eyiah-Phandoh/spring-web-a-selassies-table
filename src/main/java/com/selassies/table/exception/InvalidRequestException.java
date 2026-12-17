package com.selassies.table.exception;

/** A value that is wrong in itself, whatever the state of the restaurant's tables. */
public class InvalidRequestException extends RuntimeException {
    private final String field;

    public InvalidRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() { return field; }
}
