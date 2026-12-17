package com.selassies.table.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** @param seatingLength how long a reservation holds its table, from its start time */
@ConfigurationProperties("reservations")
public record ReservationProperties(@DefaultValue("2h") Duration seatingLength) {

    public ReservationProperties {
        if (!seatingLength.isPositive()) {
            throw new IllegalArgumentException("reservations.seating-length must be positive");
        }
    }
}
