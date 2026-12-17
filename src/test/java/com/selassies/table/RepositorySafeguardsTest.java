package com.selassies.table;

import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.Reservation;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.repository.ReservationRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;

import static com.selassies.table.ReservationConflictTest.runTogether;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// What the repositories guarantee by themselves, without the service's lock.
class RepositorySafeguardsTest {

    private static final Instant NOW = Instant.parse("2026-12-20T09:00:00Z");

    private final ReservationRepository reservations = new ReservationRepository(Clock.systemUTC());
    private final IdempotencyRepository keys = new IdempotencyRepository();

    @Test
    void cancelledReservationCannotBeSavedOver() {
        Reservation booked = reservations.save(reservation(null));
        reservations.cancelById(booked.getId());

        assertThatThrownBy(() -> reservations.save(booked)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> reservations.save(booked.cancelled())).isInstanceOf(IllegalStateException.class);

        assertThat(reservations.findById(booked.getId())).isEmpty();
        assertThat(reservations.findHistory(booked.getId())).hasSize(2);
    }

    @Test
    void savingKeepsTheStatus() {
        Reservation booked = reservations.save(reservation(null));

        assertThat(reservations.save(booked.cancelled()).isCancelled()).isTrue();
        assertThat(reservations.findById(booked.getId())).isEmpty();
    }

    @Test
    void activeKeyIsNeverReplaced() {
        IdempotencyRecord first = new IdempotencyRecord("key-1", reservation(1L), NOW.plusSeconds(60));
        IdempotencyRecord second = new IdempotencyRecord("key-1", reservation(2L), NOW.plusSeconds(90));

        assertThat(keys.saveIfUnused(first, NOW)).isTrue();
        assertThat(keys.saveIfUnused(second, NOW)).isFalse();
        assertThat(keys.findActive("key-1", NOW)).containsSame(first);

        // From the moment the first expires, its key is free again.
        assertThat(keys.saveIfUnused(second, NOW.plusSeconds(60))).isTrue();
        assertThat(keys.findActive("key-1", NOW.plusSeconds(60))).containsSame(second);
    }

    @Test
    void simultaneousUsesOfOneKeyHaveOneWinner() throws Exception {
        for (int round = 0; round < 200; round++) {
            String key = "key-" + round;
            List<IdempotencyRecord> records = IntStream.range(0, 8)
                    .mapToObj(i -> new IdempotencyRecord(key, reservation((long) i), NOW.plusSeconds(60))).toList();

            List<Object> stored = runTogether(records.stream()
                    .<Callable<Object>>map(r -> () -> keys.saveIfUnused(r, NOW)).toList());

            assertThat(stored).containsOnlyOnce(true);
            assertThat(keys.findActive(key, NOW)).containsSame(records.get(stored.indexOf(true)));
        }
    }

    private static Reservation reservation(Long id) {
        return new Reservation(id, 3L, LocalDate.of(2026, 12, 24), LocalTime.of(19, 30), 3, "Yaa Boateng", "0209988776");
    }
}
