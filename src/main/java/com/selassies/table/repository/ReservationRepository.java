package com.selassies.table.repository;

import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationAction;
import com.selassies.table.model.ReservationHistoryEntry;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Stores reservations and their history. A reservation and its history are replaced together, so no
 * change can be saved without its history entry. Nothing is ever removed: a cancelled reservation is
 * kept, and only its history remains visible.
 */
@Repository
public class ReservationRepository {

    private record Stored(Reservation current, List<ReservationHistoryEntry> history) {
    }

    private final Map<Long, Stored> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final Clock clock;

    public ReservationRepository(Clock clock) {
        this.clock = clock;
        save(new Reservation(null, 2L, LocalDate.of(2026, 12, 12), LocalTime.of(19, 0), 4, "Ama Owusu", "0244000111"));
        save(new Reservation(null, 1L, LocalDate.of(2026, 12, 12), LocalTime.of(20, 0), 2, "Kofi Mensah", "0201234567"));
    }

    public List<Reservation> findAll() {
        return store.values().stream().map(Stored::current)
                .filter(r -> !r.isCancelled())
                .sorted(Comparator.comparing(Reservation::getId)).toList();
    }

    public List<Reservation> findByDate(LocalDate date) {
        return findAll().stream().filter(r -> r.getDate().equals(date)).toList();
    }

    public Optional<Reservation> findById(Long id) {
        return Optional.ofNullable(store.get(id)).map(Stored::current).filter(r -> !r.isCancelled());
    }

    /** Oldest entry first. Empty only if no reservation ever had this id. */
    public List<ReservationHistoryEntry> findHistory(Long id) {
        Stored stored = store.get(id);
        return stored == null ? List.of() : stored.history();
    }

    /** Cancelling is final: saving over a cancelled reservation is refused, so nothing can bring it back. */
    public Reservation save(Reservation r) {
        Reservation saved = r.getId() != null ? r : r.withId(sequence.incrementAndGet());
        store.compute(saved.getId(), (id, existing) -> {
            if (existing == null) {
                return new Stored(saved, List.of(entry(ReservationAction.CREATED, null, saved)));
            }
            if (existing.current().isCancelled()) {
                throw new IllegalStateException("Reservation " + id + " is cancelled and cannot be changed");
            }
            return replace(existing, saved);
        });
        return saved;
    }

    public void cancelById(Long id) {
        store.computeIfPresent(id, (key, existing) -> existing.current().isCancelled()
                ? existing
                : replace(existing, existing.current().cancelled()));
    }

    private Stored replace(Stored existing, Reservation next) {
        List<ReservationHistoryEntry> history = new ArrayList<>(existing.history());
        history.add(next.isCancelled()
                ? entry(ReservationAction.CANCELLED, existing.current(), null)
                : entry(ReservationAction.CHANGED, existing.current(), next));
        return new Stored(next, List.copyOf(history));
    }

    private ReservationHistoryEntry entry(ReservationAction action, Reservation before, Reservation after) {
        return new ReservationHistoryEntry(action, clock.instant(), before, after);
    }
}
