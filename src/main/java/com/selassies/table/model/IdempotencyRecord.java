package com.selassies.table.model;

import java.time.Instant;

/** @param original the reservation as the key first created it, kept to recognise a retry of the same request */
public record IdempotencyRecord(String key, Reservation original, Instant expiresAt) {

    public boolean isExpired(Instant now) { return !now.isBefore(expiresAt); }
}
