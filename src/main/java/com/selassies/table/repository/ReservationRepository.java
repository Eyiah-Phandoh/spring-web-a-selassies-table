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

    public Reservation save(Reservation r) {
        Long id = r.getId() != null ? r.getId() : sequence.incrementAndGet();
        Reservation saved = new Reservation(id, r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone());
        store.compute(id, (key, existing) -> existing == null
                ? new Stored(saved, List.of(entry(ReservationAction.CREATED, null, saved)))
                : next(existing, saved, entry(ReservationAction.CHANGED, existing.current(), saved)));
        return saved;
    }

    public void cancelById(Long id) {
        store.computeIfPresent(id, (key, existing) -> existing.current().isCancelled()
                ? existing
                : next(existing, existing.current().cancelled(),
                        entry(ReservationAction.CANCELLED, existing.current(), null)));
    }

    private Stored next(Stored existing, Reservation current, ReservationHistoryEntry entry) {
        List<ReservationHistoryEntry> history = new ArrayList<>(existing.history());
        history.add(entry);
        return new Stored(current, List.copyOf(history));
    }

    private ReservationHistoryEntry entry(ReservationAction action, Reservation before, Reservation after) {
        return new ReservationHistoryEntry(action, clock.instant(), before, after);
    }
}
