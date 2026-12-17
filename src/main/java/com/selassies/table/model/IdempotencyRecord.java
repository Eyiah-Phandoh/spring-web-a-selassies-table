package com.selassies.table.model;

import java.time.Instant;

/** @param original the reservation exactly as the key first created it, whatever happened to it since */
public record IdempotencyRecord(String key, Reservation original, Instant expiresAt) {

    public boolean isExpired(Instant now) { return !now.isBefore(expiresAt); }
}
