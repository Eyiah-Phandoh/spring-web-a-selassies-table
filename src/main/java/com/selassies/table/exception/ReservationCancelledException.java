package com.selassies.table.exception;

/** A retry of a request whose reservation has been cancelled since it was made. */
public class ReservationCancelledException extends RuntimeException {
    public ReservationCancelledException(String message) { super(message); }
}
