package com.selassies.table.service;

import com.selassies.table.dto.ReservationResponse;

/** @param replayed true when an earlier request with the same key had already made this reservation */
public record ReserveTableResult(ReservationResponse reservation, boolean replayed) {
}
