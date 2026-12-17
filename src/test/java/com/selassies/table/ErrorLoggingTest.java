package com.selassies.table;

import com.selassies.table.repository.ReservationRepository;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

// What support can find in the log after a refusal or failure, and what must never be in it.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "logging.level.com.selassies.table.web=debug")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@ExtendWith(OutputCaptureExtension.class)
class ErrorLoggingTest {

    private static final String BODY = """
            {"date":"2030-01-15","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @LocalServerPort
    private int port;

    @MockitoSpyBean
    private ReservationRepository reservations;

    @Test
    void everyRefusalIsLoggedWithItsCodeAndNoGuestDetails(CapturedOutput output) {
        reserve(3, "log-test-a", BODY).statusCode(201);
        reserve(3, "log-test-b", BODY).statusCode(409);
        reserve(3, "log-test-a", BODY.replace("19:30", "12:00")).statusCode(422);
        reserve(1, "log-test-c", BODY).statusCode(422);
        given().port(port).delete("/api/reservations/3").then().statusCode(204);
        reserve(3, "log-test-a", BODY).statusCode(409);

        assertThat(linesWith(output, "request_refused")).satisfiesExactly(
                line -> assertThat(line).contains(" INFO ", "status=409 code=TABLE_TAKEN method=POST "
                        + "path=/api/tables/3/reservations reason=\"Table 3 is already taken at 19:30 on 2030-01-15\""),
                line -> assertThat(line).contains("status=422 code=KEY_REUSED"),
                line -> assertThat(line).contains("status=422 code=PARTY_TOO_LARGE", "path=/api/tables/1/reservations"),
                line -> assertThat(line).contains("status=409 code=BOOKING_CANCELLED"));
        assertThat(output).doesNotContain("Yaa Boateng", "0209988776", "log-test-");
    }

    @Test
    void unreadableBodyIsLoggedByFieldAndNeverByValue(CapturedOutput output) {
        reserve(3, "log-test-a", BODY.replace("\"2030-01-15\"", "\"0209988776\"")).statusCode(400);
        reserve(3, "log-test-a", "{not json Yaa Boateng").statusCode(400);

        assertThat(linesWith(output, "unreadable_body")).satisfiesExactly(
                line -> assertThat(line).contains("DEBUG", "field=date"),
                line -> assertThat(line).contains("DEBUG", "field=-"));
        assertThat(output).doesNotContain("Yaa Boateng", "0209988776");
    }

    @Test
    void unexpectedFailureIsLoggedOnceAndItsResponseIsUnchanged(CapturedOutput output) {
        doThrow(new IllegalStateException("storage failed for 0209988776")).when(reservations).findHistory(any());

        given().port(port).get("/api/reservations/1/history").then().statusCode(500)
                .body("keySet()", containsInAnyOrder("timestamp", "status", "error", "path"));

        assertThat(linesWith(output, "request_failed")).singleElement().asString()
                .contains("ERROR", "method=GET path=/api/reservations/1/history exception=IllegalStateException")
                .doesNotContain("0209988776");
    }

    private ValidatableResponse reserve(int table, String key, String body) {
        return given().port(port).contentType(ContentType.JSON).header("Idempotency-Key", key).body(body)
                .post("/api/tables/" + table + "/reservations").then();
    }

    private static List<String> linesWith(CapturedOutput output, String event) {
        return output.getAll().lines().filter(line -> line.contains(event)).toList();
    }
}
