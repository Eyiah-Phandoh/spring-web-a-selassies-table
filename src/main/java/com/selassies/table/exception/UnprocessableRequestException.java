package com.selassies.table.exception;

/**
 * A well-formed request that cannot be carried out against this table or idempotency key. The problem
 * is a short note on the field at fault, and the message is a full sentence about the request.
 */
public class UnprocessableRequestException extends RuntimeException {
    private final ErrorCode code;
    private final String field;
    private final String problem;

    public UnprocessableRequestException(ErrorCode code, String field, String problem, String message) {
        super(message);
        this.code = code;
        this.field = field;
        this.problem = problem;
    }

    public ErrorCode getCode() { return code; }

    public String getField() { return field; }

    public String getProblem() { return problem; }
}
