package com.selassies.table;

import com.selassies.table.config.ReservationProperties;
import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.exception.InvalidRequestException;
import com.selassies.table.exception.NotFoundException;
import com.selassies.table.exception.ReservationCancelledException;
import com.selassies.table.exception.TableTakenException;
import com.selassies.table.exception.UnprocessableRequestException;
import com.selassies.table.repository.DiningTableRepository;
import com.selassies.table.repository.IdempotencyRepository;
import com.selassies.table.repository.ReservationRepository;
import com.selassies.table.service.ReservationService;
import com.selassies.table.service.ReserveTableResult;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static com.selassies.table.ReservationConflictTest.runTogether;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

// The reserve rules and retry safety, against the real service and repositories without the web layer.
class ReserveTableServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 24);
    private static final ReserveTableRequest REQUEST = request(DAY, "19:30", 3);

    private final MutableClock clock = new MutableClock("2026-12-20T09:00:00Z");
    private final ReservationRepository reservations = spy(new ReservationRepository(clock));
    private final ReservationService service = serviceIn("Africa/Accra");

    @Test
    void firstRequestMakesAReservation() {
        ReserveTableResult result = service.reserve(3L, "key-1", REQUEST);

        assertThat(result.replayed()).isFalse();
        assertThat(result.reservation()).isEqualTo(new ReservationResponse(
                3L, 3L, DAY, LocalTime.of(19, 30), 3, "Yaa Boateng", "0209988776"));
    }

    @Test
    void retryGetsTheOriginalReservationAndMakesNoDuplicate() {
        ReserveTableResult first = service.reserve(3L, "key-1", REQUEST);
        ReserveTableResult retry = service.reserve(3L, "key-1", REQUEST);

        assertThat(retry.replayed()).isTrue();
        assertThat(retry.reservation()).isEqualTo(first.reservation());
        assertThat(service.list(DAY)).containsExactly(first.reservation());
        assertThat(service.history(first.reservation().id())).hasSize(1);
    }

    @Test
    void extraSpacesDoNotMakeARetryDifferent() {
        service.reserve(3L, "key-1", REQUEST);

        ReserveTableResult retry = service.reserve(3L, "key-1",
                new ReserveTableRequest(null, DAY, LocalTime.of(19, 30), 3, "  Yaa Boateng ", " 0209988776 "));

        assertThat(retry.replayed()).isTrue();
        assertThat(retry.reservation().guestName()).isEqualTo("Yaa Boateng");
    }

    @Test
    void keyCannotBeReusedForDifferentDetailsOrAnotherTable() {
        service.reserve(3L, "key-1", REQUEST);

        assertKeyRefused(() -> service.reserve(4L, "key-1", REQUEST));
        assertKeyRefused(() -> service.reserve(3L, "key-1", request(DAY, "12:00", 3)));
        assertKeyRefused(() -> service.reserve(3L, "key-1", request(DAY.plusDays(1), "19:30", 3)));
        assertKeyRefused(() -> service.reserve(3L, "key-1", request(DAY, "19:30", 2)));
        assertKeyRefused(() -> service.reserve(3L, "key-1",
                new ReserveTableRequest(null, DAY, LocalTime.of(19, 30), 3, "Kofi Mensah", "0209988776")));
        assertKeyRefused(() -> service.reserve(3L, "key-1",
                new ReserveTableRequest(null, DAY, LocalTime.of(19, 30), 3, "Yaa Boateng", "0200000000")));
        assertThat(service.list(null)).hasSize(3);
    }

    @Test
    void simultaneousCopiesOfOneRequestMakeOneBookingAndOneReplay() throws Exception {
        for (int round = 0; round < 200; round++) {
            LocalDate day = DAY.plusDays(round);
            String key = "key-" + round;

            List<Object> results = runTogether(List.of(
                    () -> service.reserve(3L, key, request(day, "19:30", 3)),
                    () -> service.reserve(3L, key, request(day, "19:30", 3))));

            assertThat(results).hasOnlyElementsOfType(ReserveTableResult.class);
            List<ReserveTableResult> replies = results.stream().map(ReserveTableResult.class::cast).toList();
            assertThat(replies).extracting(ReserveTableResult::replayed).containsExactlyInAnyOrder(true, false);
            assertThat(replies.get(0).reservation()).isEqualTo(replies.get(1).reservation());
            assertThat(service.list(day)).hasSize(1);
        }
    }

    @Test
    void simultaneousRequestsWithDifferentKeysMakeOneBookingAndOneClash() throws Exception {
        for (int round = 0; round < 200; round++) {
            LocalDate day = DAY.plusDays(round);
            String key = "key-" + round;

            List<Object> results = runTogether(List.of(
                    () -> service.reserve(3L, key + "-a", request(day, "19:30", 3)),
                    () -> service.reserve(3L, key + "-b", request(day, "20:00", 2))));

            assertThat(results).filteredOn(ReserveTableResult.class::isInstance).hasSize(1);
            assertThat(results).filteredOn(TableTakenException.class::isInstance).hasSize(1);
        }
    }

    @Test
    void retryAfterACancelIsRefusedAndDoesNotReviveTheReservation() {
        Long id = service.reserve(3L, "key-1", REQUEST).reservation().id();
        service.delete(id);

        assertThatThrownBy(() -> service.reserve(3L, "key-1", REQUEST))
                .isInstanceOf(ReservationCancelledException.class);
        assertThat(service.list(DAY)).isEmpty();
        assertThat(service.history(id)).hasSize(2);
    }

    @Test
    void cancelledReservationsKeyStillCannotBeReusedForADifferentRequest() {
        service.delete(service.reserve(3L, "key-1", REQUEST).reservation().id());

        assertKeyRefused(() -> service.reserve(4L, "key-1", REQUEST));
    }

    @Test
    void retryAfterAChangeGetsTheReservationAsItStandsNow() {
        Long id = service.reserve(3L, "key-1", REQUEST).reservation().id();
        ReservationResponse changed = service.update(id, new ReservationRequest(
                4L, DAY, LocalTime.of(20, 0), 5, "Yaa Boateng", "0209988776"));

        assertThat(service.reserve(3L, "key-1", REQUEST)).isEqualTo(new ReserveTableResult(changed, true));
        assertThat(service.list(DAY)).containsExactly(changed);
        assertThat(service.history(id)).hasSize(2);
    }

    @Test
    void retryIsRecognisedUntilTheKeyExpiresAndThenClashesWithItsOwnReservation() {
        service.reserve(3L, "key-1", REQUEST);

        clock.advance(Duration.ofHours(24).minusSeconds(1));
        assertThat(service.reserve(3L, "key-1", REQUEST).replayed()).isTrue();

        clock.advance(Duration.ofSeconds(1));
        assertThatThrownBy(() -> service.reserve(3L, "key-1", REQUEST)).isInstanceOf(TableTakenException.class);
        assertThat(service.list(DAY)).hasSize(1);
    }

    @Test
    void expiredKeyCanBeUsedAgainBeforeCleanupAndItsRetriesAreRecognised() {
        Long first = service.reserve(3L, "key-1", REQUEST).reservation().id();
        service.delete(first);
        clock.advance(Duration.ofHours(24));

        ReserveTableResult second = service.reserve(3L, "key-1", REQUEST);
        ReserveTableResult retry = service.reserve(3L, "key-1", REQUEST);

        assertThat(second.replayed()).isFalse();
        assertThat(retry).isEqualTo(new ReserveTableResult(second.reservation(), true));
    }

    @Test
    void retryAfterTheReservedTimeHasPassedIsStillRecognised() {
        ReserveTableRequest soon = request(LocalDate.of(2026, 12, 20), "10:00", 3);
        service.reserve(3L, "key-1", soon);
        clock.advance(Duration.ofHours(2));

        assertThat(service.reserve(3L, "key-1", soon).replayed()).isTrue();
    }

    @Test
    void refusedRequestLeavesItsKeyUnused() {
        Long blocking = service.reserve(3L, "key-1", REQUEST).reservation().id();
        assertThatThrownBy(() -> service.reserve(3L, "key-2", REQUEST)).isInstanceOf(TableTakenException.class);

        service.delete(blocking);

        assertThat(service.reserve(3L, "key-2", REQUEST).replayed()).isFalse();
    }

    @Test
    void failedSaveLeavesNoReservationAndReleasesTheKey() {
        doThrow(new IllegalStateException("storage failed")).doCallRealMethod().when(reservations).save(any());
        assertThatThrownBy(() -> service.reserve(3L, "key-1", REQUEST)).isInstanceOf(IllegalStateException.class);
        assertThat(service.list(DAY)).isEmpty();

        assertThat(service.reserve(3L, "key-1", REQUEST).replayed()).isFalse();
        assertThat(service.list(DAY)).hasSize(1);
    }

    @Test
    void unknownTableIsNotFound() {
        assertThatThrownBy(() -> service.reserve(99L, "key-1", REQUEST)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void partyMustFitTheTable() {
        assertThat(service.reserve(3L, "key-1", request(DAY, "19:30", 4)).replayed()).isFalse();

        assertThatThrownBy(() -> service.reserve(1L, "key-2", request(DAY, "19:30", 3)))
                .isInstanceOfSatisfying(UnprocessableRequestException.class,
                        ex -> assertThat(ex.getField()).isEqualTo("partySize"))
                .hasMessage("A party of 3 is too large for this table, which seats 2.");
    }

    @Test
    void pastTimesAreRefusedByTheRestaurantsClock() {
        // 09:00 in Accra is 18:00 in Tokyo on the same day.
        LocalDate today = LocalDate.of(2026, 12, 20);
        ReservationService tokyo = serviceIn("Asia/Tokyo");

        assertPast("time", () -> service.reserve(3L, "key-1", request(today, "08:59", 3)));
        assertPast("date", () -> service.reserve(3L, "key-1", request(today.minusDays(1), "19:30", 3)));
        assertPast("time", () -> tokyo.reserve(3L, "key-1", request(today, "17:59", 3)));
        assertThat(service.reserve(3L, "key-1", request(today, "09:00", 3)).replayed()).isFalse();
    }

    private ReservationService serviceIn(String zone) {
        return new ReservationService(reservations, new DiningTableRepository(), new IdempotencyRepository(), clock,
                new ReservationProperties(Duration.ofHours(2), ZoneId.of(zone), Duration.ofHours(24)));
    }

    private static ReserveTableRequest request(LocalDate date, String time, int partySize) {
        return new ReserveTableRequest(null, date, LocalTime.parse(time), partySize, "Yaa Boateng", "0209988776");
    }

    private static void assertKeyRefused(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(UnprocessableRequestException.class,
                ex -> assertThat(ex.getField()).isEqualTo("Idempotency-Key"));
    }

    private static void assertPast(String field, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(InvalidRequestException.class,
                ex -> assertThat(ex.getField()).isEqualTo(field));
    }
}
