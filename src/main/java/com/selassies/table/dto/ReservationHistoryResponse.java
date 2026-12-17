package com.selassies.table.dto;

import com.selassies.table.model.ReservationAction;

import java.time.Instant;

public record ReservationHistoryResponse(ReservationAction action, Instant at,
                                         ReservationResponse before, ReservationResponse after) {
}
