package com.selassies.table.repository;

import com.selassies.table.model.IdempotencyRecord;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class IdempotencyRepository {

    private final Map<String, IdempotencyRecord> store = new ConcurrentHashMap<>();

    /** Ignores an expired key, so its lifetime does not depend on when cleanup runs. */
    public Optional<IdempotencyRecord> findActive(String key, Instant now) {
        return Optional.ofNullable(store.get(key)).filter(r -> !r.isExpired(now));
    }

    public void save(IdempotencyRecord idempotencyRecord) { store.put(idempotencyRecord.key(), idempotencyRecord); }

    public void deleteExpired(Instant now) { store.values().removeIf(r -> r.isExpired(now)); }
}
