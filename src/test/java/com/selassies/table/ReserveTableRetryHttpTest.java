package com.selassies.table;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import static com.selassies.table.ReservationConflictTest.runTogether;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

// The owner's problem end to end: the app times out and sends the same reservation again over the network.
// A few rounds are enough here, because ReserveTableServiceTest runs the same race many more times.
// The context is discarded afterwards so that LegacyContractTest, which is configured alike, starts clean.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ReserveTableRetryHttpTest {

    private static final int ROUNDS = 5;

    @LocalServerPort
    private int port;

    @Test
    void sameRequestSentTwiceAtOnceMakesOneReservation() throws Exception {
        LocalDate firstDay = LocalDate.now().plusDays(30);
        for (int round = 0; round < ROUNDS; round++) {
            // Each round has its own date and key, so nothing from an earlier one can affect it.
            String day = firstDay.plusDays(round).toString();
            String key = "retry-test-" + round;

            List<Response> responses = runTogether(List.of(() -> reserve(key, day), () -> reserve(key, day)))
                    .stream().map(Response.class::cast).toList();

            assertThat(responses).extracting(Response::statusCode).containsOnly(201);
            assertThat(responses.get(0).asString()).isEqualTo(responses.get(1).asString());
            assertThat(responses.get(0).header("Location")).isEqualTo(responses.get(1).header("Location"));
            assertThat(responses).extracting(r -> r.header("Idempotency-Replayed"))
                    .filteredOn(Objects::nonNull).containsExactly("true");
            assertThat(given().port(port).get("/api/reservations?date=" + day).jsonPath().getList("$")).hasSize(1);
        }
    }

    private Response reserve(String key, String day) {
        return given().port(port).contentType(ContentType.JSON).header("Idempotency-Key", key)
                .body("""
                        {"date":"%s","time":"19:30","partySize":3,
                         "guestName":"Yaa Boateng","phone":"0209988776"}
                        """.formatted(day))
                .post("/api/tables/3/reservations");
    }
}
