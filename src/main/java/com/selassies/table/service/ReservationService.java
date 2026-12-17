package com.selassies.table.service;

import com.selassies.table.config.ReservationProperties;
import com.selassies.table.dto.ReservationHistoryResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationHistoryEntry;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.ReservationRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final DiningTableRepository tables;
    private final Duration seatingLength;

    /**
     * Held by every write, so nothing can change between checking a reservation and saving it.
     * One lock covers all tables because an update can move a reservation from one to another.
     */
    private final Lock writeLock = new ReentrantLock();

    public ReservationService(ReservationRepository reservations, DiningTableRepository tables,
                              ReservationProperties properties) {
        this.reservations = reservations;
        this.tables = tables;
        this.seatingLength = properties.seatingLength();
    }

    public List<ReservationResponse> list(LocalDate date) {
        List<Reservation> found = date == null ? reservations.findAll() : reservations.findByDate(date);
        return found.stream().map(ReservationService::toResponse).toList();
    }

    public ReservationResponse get(Long id) { return toResponse(find(id)); }

    public List<ReservationHistoryResponse> history(Long id) {
        List<ReservationHistoryEntry> entries = reservations.findHistory(id);
        if (entries.isEmpty()) {
            throw notFound(id);
        }
        return entries.stream().map(ReservationService::toHistoryResponse).toList();
    }

    public ReservationResponse create(ReservationRequest request) {
        return locked(() -> toResponse(book(toReservation(null, request))));
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        return locked(() -> {
            find(id);
            return toResponse(book(toReservation(id, request)));
        });
    }

    public void delete(Long id) {
        locked(() -> {
            find(id);
            reservations.cancelById(id);
            return null;
        });
    }

    /** Saves a new or changed reservation if its table exists and is free. Call with the lock held. */
    private Reservation book(Reservation reservation) {
        requireTable(reservation.getTableId());
        requireFree(reservation);
        return reservations.save(reservation);
    }

    private void requireFree(Reservation wanted) {
        boolean taken = reservations.findAll().stream()
                .filter(other -> other.getTableId().equals(wanted.getTableId()))
                .filter(other -> !other.getId().equals(wanted.getId()))
                .anyMatch(other -> overlap(wanted, other));
        if (taken) {
            throw new TableTakenException("Table " + wanted.getTableId() + " is already taken at "
                    + wanted.getTime() + " on " + wanted.getDate());
        }
    }

    /** All seatings last equally long, so two overlap when they start less than one seating apart. */
    private boolean overlap(Reservation a, Reservation b) {
        return Duration.between(a.getStart(), b.getStart()).abs().compareTo(seatingLength) < 0;
    }

    private <T> T locked(Supplier<T> write) {
        writeLock.lock();
        try {
            return write.get();
        } finally {
            writeLock.unlock();
        }
    }

    private Reservation find(Long id) {
        return reservations.findById(id).orElseThrow(() -> notFound(id));
    }

    private static NotFoundException notFound(Long id) {
        return new NotFoundException("Reservation " + id + " not found");
    }

    private void requireTable(Long tableId) {
        if (!tables.existsById(tableId)) {
            throw new NotFoundException("Table " + tableId + " not found");
        }
    }

    private static Reservation toReservation(Long id, ReservationRequest request) {
        return new Reservation(id, request.tableId(), request.date(), request.time(),
                request.partySize(), request.guestName(), request.phone());
    }

    private static ReservationHistoryResponse toHistoryResponse(ReservationHistoryEntry entry) {
        return new ReservationHistoryResponse(entry.action(), entry.at(),
                entry.before() == null ? null : toResponse(entry.before()),
                entry.after() == null ? null : toResponse(entry.after()));
    }

    static ReservationResponse toResponse(Reservation r) {
        return new ReservationResponse(r.getId(), r.getTableId(), r.getDate(), r.getTime(),
                r.getPartySize(), r.getGuestName(), r.getPhone());
    }
}
