package com.selassies.table.exception;

/** Tells apart errors that share a status but need a different reaction. Part of the API: do not rename. */
public enum ErrorCode {
    TABLE_TAKEN,
    BOOKING_CANCELLED,
    PARTY_TOO_LARGE,
    KEY_REUSED
}
