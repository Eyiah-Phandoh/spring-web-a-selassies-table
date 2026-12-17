package com.selassies.table;

import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.scheduling.IdempotencyKeyCleanup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

// Checks what cleanup does and that it is scheduled, separately, so that neither test waits for a clock.
@SpringBootTest
class IdempotencyKeyCleanupTest {

    @Autowired
    private ScheduledTaskHolder scheduler;

    @Test
    void cleanupDeletesOnlyExpiredKeys() {
        MutableClock clock = new MutableClock("2026-12-20T09:00:00Z");
        IdempotencyRepository keys = new IdempotencyRepository();
        Instant beforeEitherExpires = clock.instant();
        keys.saveIfUnused(keyLasting("expired", Duration.ofMinutes(1), clock), clock.instant());
        keys.saveIfUnused(keyLasting("current", Duration.ofHours(1), clock), clock.instant());
        clock.advance(Duration.ofMinutes(1));

        new IdempotencyKeyCleanup(keys, clock).deleteExpiredKeys();

        // Looking from before the expiry tells a deleted key apart from one that is only ignored.
        assertThat(keys.findActive("expired", beforeEitherExpires)).isEmpty();
        assertThat(keys.findActive("current", beforeEitherExpires)).isPresent();
    }

    @Test
    void cleanupIsScheduledEveryHour() {
        assertThat(scheduler.getScheduledTasks())
                .filteredOn(task -> task.toString().endsWith("IdempotencyKeyCleanup.deleteExpiredKeys"))
                .singleElement()
                .satisfies(task -> assertThat(((FixedDelayTask) task.getTask()).getIntervalDuration())
                        .isEqualTo(Duration.ofHours(1)));
    }

    private static IdempotencyRecord keyLasting(String key, Duration lifetime, MutableClock clock) {
        return new IdempotencyRecord(key, new Reservation(3L, 3L, LocalDate.of(2026, 12, 24), LocalTime.of(19, 30),
                3, "Yaa Boateng", "0209988776"), clock.instant().plus(lifetime));
    }
}
