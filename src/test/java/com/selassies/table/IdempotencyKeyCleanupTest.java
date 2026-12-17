package com.selassies.table;

import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.IdempotencyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

// Runs the real schedule, so it also proves that cleanup is switched on.
@SpringBootTest(properties = "reservations.key-cleanup-interval=50ms")
class IdempotencyKeyCleanupTest {

    @Autowired
    private IdempotencyRepository keys;

    @Test
    void scheduledCleanupDeletesOnlyExpiredKeys() {
        Instant now = Instant.now();
        Instant beforeEitherExpired = now.minusSeconds(60);
        keys.saveIfUnused(keyExpiringAt("current", now.plus(Duration.ofHours(1))), now);
        keys.saveIfUnused(keyExpiringAt("expired", now.minusSeconds(1)), now);

        // Looking from before the expiry tells a deleted key apart from one that is only ignored.
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(keys.findActive("expired", beforeEitherExpired)).isEmpty());
        assertThat(keys.findActive("current", beforeEitherExpired)).isPresent();
    }

    private static IdempotencyRecord keyExpiringAt(String key, Instant expiresAt) {
        return new IdempotencyRecord(key, new Reservation(3L, 3L, LocalDate.of(2026, 12, 24), LocalTime.of(19, 30),
                3, "Yaa Boateng", "0209988776"), expiresAt);
    }
}
