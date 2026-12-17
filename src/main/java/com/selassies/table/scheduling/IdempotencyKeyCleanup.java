package com.selassies.table.scheduling;

import com.selassies.table.repository.IdempotencyRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
public class IdempotencyKeyCleanup {

    private final IdempotencyRepository keys;
    private final Clock clock;

    public IdempotencyKeyCleanup(IdempotencyRepository keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${reservations.key-cleanup-interval:1h}")
    public void deleteExpiredKeys() { keys.deleteExpired(clock.instant()); }
}
