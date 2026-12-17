package com.selassies.table.service;

import com.selassies.table.config.ReservationProperties;
import com.selassies.table.dto.ReservationHistoryResponse;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.dto.TableResponse;
import com.selassies.table.exception.ErrorCode;
import com.selassies.table.exception.InvalidRequestException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.ReservationCancelledException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.exception.UnprocessableRequestException;
import com.selassies.table.model.DiningTable;
import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.Reservation;
import com.selassies.table.model.ReservationHistoryEntry;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Stream;

@Service
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private final ReservationRepository reservations;
    private final DiningTableRepository tables;
    private final IdempotencyRepository keys;
    private final Clock clock;
    private final ReservationProperties properties;

    /**
     * Held by every write, so nothing can change between checking a reservation and saving it.
     * One lock covers all tables because an update can move a reservation from one to another.
     */
    private final Lock writeLock = new ReentrantLock();

    public ReservationService(ReservationRepository reservations, DiningTableRepository tables,
                              IdempotencyRepository keys, Clock clock, ReservationProperties properties) {
        this.reservations = reservations;
        this.tables = tables;
        this.keys = keys;
        this.clock = clock;
        this.properties = properties;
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
        return locked(() -> {
            requireTable(request.tableId());
            return toResponse(saveFromOldRoute(toReservation(null, request)));
        });
    }

    /**
     * Reserves a table once per key. The key is checked before anything else, so a retry gets the
     * original reservation back instead of clashing with it. Only a success is remembered: after a
     * failure the key is unused and the client can retry with it.
     */
    public ReserveTableResult reserve(Long tableId, String key, ReserveTableRequest request) {
        if (request.tableId() != null && !request.tableId().equals(tableId)) {
            throw new InvalidRequestException("tableId", "must match the table in the path");
        }
        Reservation wanted = new Reservation(null, tableId, request.date(), request.time(),
                request.partySize(), request.guestName(), request.phone());
        return locked(() -> {
            Instant now = clock.instant();
            Optional<IdempotencyRecord> earlier = keys.findActive(key, now);
            if (earlier.isPresent()) {
                return replay(earlier.get(), wanted);
            }
            Reservation saved = reserve(wanted, now);
            keys.save(new IdempotencyRecord(key, saved, now.plus(properties.keyLifetime())));
            return new ReserveTableResult(toResponse(saved), false);
        });
    }

    /** Confirms the original reservation only while it stands, so a retry never confirms a cancelled one. */
    private ReserveTableResult replay(IdempotencyRecord earlier, Reservation wanted) {
        if (!earlier.original().hasSameDetailsAs(wanted)) {
            throw new UnprocessableRequestException(ErrorCode.KEY_REUSED,
                    "Idempotency-Key", "was already used for a different request");
        }
        Long id = earlier.original().getId();
        if (reservations.findById(id).isEmpty()) {
            throw new ReservationCancelledException("Reservation " + id
                    + " was cancelled. Use a new Idempotency-Key to book again.");
        }
        return new ReserveTableResult(toResponse(earlier.original()), true);
    }

    /** The reservation rules without the key, which belongs to the HTTP client. Call with the lock held. */
    private Reservation reserve(Reservation wanted, Instant now) {
        DiningTable table = requireTable(wanted.getTableId());
        requireNotPast(wanted.getStart(), now);
        if (!fits(wanted.getPartySize(), table)) {
            throw new UnprocessableRequestException(ErrorCode.PARTY_TOO_LARGE,
                    "partySize", "must be at most " + table.getSeats() + " for this table");
        }
        return saveIfFree(wanted);
    }

    /**
     * Tables that could be reserved right now, smallest first so that large ones are left for large
     * parties. Uses the rules that reserving uses, but holds nothing: only a reservation does.
     */
    public List<TableResponse> findAvailableTables(LocalDate date, LocalTime time, int partySize) {
        requireNotPast(date.atTime(time), clock.instant());
        return tables.findAll().stream()
                .filter(table -> fits(partySize, table))
                .filter(table -> isFree(new Reservation(null, table.getId(), date, time, partySize, null, null)))
                .sorted(Comparator.comparingInt(DiningTable::getSeats).thenComparing(DiningTable::getId))
                .map(TableService::toResponse)
                .toList();
    }

    private static boolean fits(int partySize, DiningTable table) { return partySize <= table.getSeats(); }

    private void requireNotPast(LocalDateTime start, Instant now) {
        LocalDateTime restaurantNow = LocalDateTime.ofInstant(now, properties.timeZone());
        if (start.isBefore(restaurantNow)) {
            String field = start.toLocalDate().isBefore(restaurantNow.toLocalDate()) ? "date" : "time";
            throw new InvalidRequestException(field, "must not be in the past");
        }
    }

    public ReservationResponse update(Long id, ReservationRequest request) {
        return locked(() -> {
            find(id);
            requireTable(request.tableId());
            return toResponse(saveFromOldRoute(toReservation(id, request)));
        });
    }

    public void delete(Long id) {
        locked(() -> {
            find(id);
            reservations.cancelById(id);
            return null;
        });
    }

    /** Call with the lock held. */
    private Reservation saveIfFree(Reservation reservation) {
        if (!isFree(reservation)) {
            throw new TableTakenException("Table " + reservation.getTableId() + " is already taken at "
                    + reservation.getTime() + " on " + reservation.getDate());
        }
        return reservations.save(reservation);
    }

    /**
     * Until the restaurant chooses otherwise, the old routes double-book as they always have. The
     * warning shows how often that still happens, and so when it is safe to start refusing clashes.
     */
    private Reservation saveFromOldRoute(Reservation reservation) {
        if (properties.refuseClashesOnOldRoutes()) {
            return saveIfFree(reservation);
        }
        List<Long> clashes = findClashes(reservation).map(Reservation::getId).toList();
        Reservation saved = reservations.save(reservation);
        if (!clashes.isEmpty()) {
            log.warn("Old route double-booked table {} at {} on {}: reservation {} overlaps {}",
                    saved.getTableId(), saved.getTime(), saved.getDate(), saved.getId(), clashes);
        }
        return saved;
    }

    private boolean isFree(Reservation wanted) { return findClashes(wanted).findAny().isEmpty(); }

    private Stream<Reservation> findClashes(Reservation wanted) {
        return reservations.findAll().stream()
                .filter(other -> other.getTableId().equals(wanted.getTableId()))
                .filter(other -> !other.getId().equals(wanted.getId()))
                .filter(other -> overlap(wanted, other));
    }

    /** All seatings last equally long, so two overlap when they start less than one seating apart. */
    private boolean overlap(Reservation a, Reservation b) {
        return Duration.between(a.getStart(), b.getStart()).abs().compareTo(properties.seatingLength()) < 0;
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

    private DiningTable requireTable(Long tableId) {
        return tables.findById(tableId)
                .orElseThrow(() -> new NotFoundException("Table " + tableId + " not found"));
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
