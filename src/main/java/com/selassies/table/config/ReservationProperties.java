package com.selassies.table.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.time.ZoneId;

/**
 * @param seatingLength how long a reservation holds its table, from its start time
 * @param timeZone      the restaurant's time zone, which decides whether a time is in the past
 * @param keyLifetime   how long a retry with the same idempotency key is recognised
 * @param refuseClashesOnOldRoutes whether POST and PUT /api/reservations refuse a taken table, or double-book
 *                                 and log a warning as the booking app has always known them to
 */
@ConfigurationProperties("reservations")
public record ReservationProperties(@DefaultValue("2h") Duration seatingLength,
                                    @DefaultValue("Africa/Accra") ZoneId timeZone,
                                    @DefaultValue("24h") Duration keyLifetime,
                                    @DefaultValue("false") boolean refuseClashesOnOldRoutes) {

    public ReservationProperties {
        requirePositive(seatingLength, "seating-length");
        requirePositive(keyLifetime, "key-lifetime");
    }

    private static void requirePositive(Duration value, String name) {
        if (!value.isPositive()) {
            throw new IllegalArgumentException("reservations." + name + " must be positive");
        }
    }
}
