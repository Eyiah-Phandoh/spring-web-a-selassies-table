package com.selassies.table.model;

import java.time.Instant;

/** One change to a reservation. {@code before} is null for a creation and {@code after} for a cancellation. */
public record ReservationHistoryEntry(ReservationAction action, Instant at, Reservation before, Reservation after) {
}
