package com.selassies.table;

import com.selassies.table.config.ReservationProperties;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.repository.ReservationRepository;
import com.selassies.table.service.ReservationService;
import com.selassies.table.service.ReserveTableResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The clash rule, against the real service and repositories without the web layer.
class ReservationConflictTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 24);

    private final ReservationService service = serviceWithSeatingOf(Duration.ofHours(2));

    @ParameterizedTest
    @CsvSource({
            "2026-12-24T19:00, 2026-12-24T21:00",
            "2026-12-24T19:00, 2026-12-24T17:00",
            "2026-12-24T23:00, 2026-12-25T01:00",
            "2026-12-24T19:00, 2026-12-25T19:00"})
    void seatingsThatDoNotOverlapAreBothBooked(LocalDateTime first, LocalDateTime second) {
        service.create(request(3, first));

        assertThatCode(() -> service.create(request(3, second))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-24T19:00, 2026-12-24T19:00",
            "2026-12-24T19:00, 2026-12-24T20:59",
            "2026-12-24T19:00, 2026-12-24T17:01",
            "2026-12-24T23:00, 2026-12-24T23:30",
            "2026-12-24T23:00, 2026-12-25T00:30",
            "2026-12-25T00:30, 2026-12-24T23:00"})
    void overlappingSeatingsAreRefused(LocalDateTime first, LocalDateTime second) {
        service.create(request(3, first));

        assertThatThrownBy(() -> service.create(request(3, second))).isInstanceOf(TableTakenException.class);
    }

    @Test
    void anotherTableIsFreeAtTheSameTime() {
        service.create(request(3, DAY.atTime(19, 0)));

        assertThatCode(() -> service.create(request(4, DAY.atTime(19, 0)))).doesNotThrowAnyException();
    }

    @Test
    void seatingLengthIsConfigurable() {
        ReservationService shortSeatings = serviceWithSeatingOf(Duration.ofMinutes(90));
        shortSeatings.create(request(3, DAY.atTime(19, 0)));

        assertThatCode(() -> shortSeatings.create(request(3, DAY.atTime(20, 30)))).doesNotThrowAnyException();
    }

    @Test
    void reservationDoesNotClashWithItself() {
        ReservationResponse booked = service.create(request(3, DAY.atTime(19, 0)));

        assertThat(service.update(booked.id(), request(3, DAY.atTime(19, 30))).time()).isEqualTo(LocalTime.of(19, 30));
    }

    @Test
    void movingAReservationFreesItsOldSlot() {
        ReservationResponse booked = service.create(request(3, DAY.atTime(19, 0)));
        service.update(booked.id(), request(4, DAY.atTime(19, 0)));

        assertThatCode(() -> service.create(request(3, DAY.atTime(19, 0)))).doesNotThrowAnyException();
    }

    @Test
    void simultaneousRequestsForOneSlotMakeOneBooking() throws Exception {
        for (int round = 0; round < 50; round++) {
            LocalDateTime slot = DAY.plusDays(round).atTime(19, 0);

            List<Object> results = runTogether(Collections.nCopies(8, () -> service.create(request(3, slot))));

            assertThat(results).filteredOn(ReservationResponse.class::isInstance).hasSize(1);
            assertThat(results).filteredOn(TableTakenException.class::isInstance).hasSize(7);
            assertThat(service.list(slot.toLocalDate())).hasSize(1);
        }
    }

    @Test
    void changeAndNewReservationRacingForOneSlotHaveOneWinner() throws Exception {
        LocalDate firstDay = LocalDate.now().plusDays(30);
        for (int round = 0; round < 200; round++) {
            LocalDateTime slot = firstDay.plusDays(round).atTime(19, 0);
            String key = "race-" + round;
            ReservationResponse onTable4 = service.create(request(4, slot));

            List<Object> results = runTogether(List.of(
                    () -> service.update(onTable4.id(), request(3, slot)),
                    () -> service.reserve(3L, key, new ReserveTableRequest(
                            null, slot.toLocalDate(), slot.toLocalTime(), 2, "Kofi Mensah", "0201234567"))));

            boolean changeWon = results.get(0) instanceof ReservationResponse;
            boolean reservationWon = results.get(1) instanceof ReserveTableResult;
            assertThat(changeWon).isNotEqualTo(reservationWon);
            assertThat(results.get(changeWon ? 1 : 0)).isInstanceOf(TableTakenException.class);
            assertThat(service.list(slot.toLocalDate())).filteredOn(r -> r.tableId() == 3).hasSize(1);
            if (reservationWon) {
                assertThat(service.get(onTable4.id())).isEqualTo(onTable4);
                assertThat(service.history(onTable4.id())).hasSize(1);
            }
        }
    }

    @Test
    void simultaneousChangeCannotReviveACancelledReservation() throws Exception {
        for (int round = 0; round < 500; round++) {
            LocalDateTime slot = DAY.plusDays(round).atTime(19, 0);
            Long id = service.create(request(3, slot)).id();

            runTogether(List.of(
                    () -> service.update(id, request(3, slot.plusMinutes(30))),
                    () -> { service.delete(id); return "cancelled"; }));

            assertThatThrownBy(() -> service.get(id)).isInstanceOf(NotFoundException.class);
        }
    }

    @Test
    void simultaneousCancellationsCancelOnce() throws Exception {
        for (int round = 0; round < 500; round++) {
            Long id = service.create(request(3, DAY.plusDays(round).atTime(19, 0))).id();
            Callable<Object> cancel = () -> { service.delete(id); return "cancelled"; };

            List<Object> results = runTogether(List.of(cancel, cancel));

            assertThat(results).filteredOn("cancelled"::equals).hasSize(1);
            assertThat(results).filteredOn(NotFoundException.class::isInstance).hasSize(1);
            assertThat(service.history(id)).hasSize(2);
        }
    }

    /** Starts all calls at the same moment and returns each one's result or exception. */
    static List<Object> runTogether(List<Callable<Object>> calls) throws Exception {
        CyclicBarrier start = new CyclicBarrier(calls.size());
        try (ExecutorService threads = Executors.newFixedThreadPool(calls.size())) {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> call : calls) {
                futures.add(threads.submit(() -> {
                    start.await();
                    try {
                        return call.call();
                    } catch (RuntimeException ex) {
                        return ex;
                    }
                }));
            }
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private static ReservationService serviceWithSeatingOf(Duration length) {
        Clock clock = Clock.systemUTC();
        return new ReservationService(new ReservationRepository(clock), new DiningTableRepository(),
                new IdempotencyRepository(), clock,
                new ReservationProperties(length, ZoneOffset.UTC, Duration.ofHours(24)));
    }

    private static ReservationRequest request(long tableId, LocalDateTime start) {
        return new ReservationRequest(tableId, start.toLocalDate(), start.toLocalTime(), 2, "Yaa Boateng", "0209988776");
    }
}
