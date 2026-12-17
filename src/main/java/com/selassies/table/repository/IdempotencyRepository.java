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

    /**
     * Stores a record unless its key is still active, in one atomic step. An expired record is
     * replaced even if cleanup has not reached it yet, which putIfAbsent would not do.
     *
     * @return false if the key is active, in which case its record is left as it was
     */
    public boolean saveIfUnused(IdempotencyRecord idempotencyRecord, Instant now) {
        return store.compute(idempotencyRecord.key(), (key, existing) ->
                existing == null || existing.isExpired(now) ? idempotencyRecord : existing) == idempotencyRecord;
    }

    public void deleteExpired(Instant now) { store.values().removeIf(r -> r.isExpired(now)); }
}
