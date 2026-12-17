package com.selassies.table;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;

/**
 * Pins what the booking app can see on the existing routes beyond what the original tests check.
 * It records how they behave, not how they should: some rules here are looser than the owner wants.
 * Runs over real HTTP because the body for malformed JSON comes from the servlet container's
 * error dispatch, which MockMvc does not perform.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LegacyContractTest {

    private static final String BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @LocalServerPort
    private int port;

    @Test
    void reservationResponseHasExactlyTheseFields() {
        createReservation(BODY).statusCode(201)
                .body("keySet()", containsInAnyOrder(
                        "id", "tableId", "date", "time", "partySize", "guestName", "phone"))
                .body("date", equalTo("2026-12-24"))
                .body("time", equalTo("19:30:00"))
                .body("phone", equalTo("0209988776"));
    }

    @Test
    void notFoundErrorHasExactlyTheseFields() {
        api().get("/api/reservations/999").then().statusCode(404)
                .body("keySet()", containsInAnyOrder("timestamp", "status", "error", "message", "fields"))
                .body("status", equalTo(404))
                .body("error", equalTo("Not Found"))
                .body("message", equalTo("Reservation 999 not found"))
                .body("fields", anEmptyMap());
    }

    @Test
    void validationErrorNamesEachInvalidField() {
        createReservation("{\"tableId\":3,\"partySize\":0,\"guestName\":\"\"}").statusCode(400)
                .body("keySet()", containsInAnyOrder("timestamp", "status", "error", "message", "fields"))
                .body("message", equalTo("Invalid request"))
                .body("fields.keySet()", containsInAnyOrder("date", "time", "partySize", "guestName", "phone"));
    }

    @Test
    void malformedJsonKeepsTheFrameworkErrorBody() {
        createReservation("{not json").statusCode(400)
                .body("keySet()", containsInAnyOrder("timestamp", "status", "error", "path"))
                .body("error", equalTo("Bad Request"))
                .body("path", equalTo("/api/reservations"));
    }

    @Test
    void oldCreateAcceptsAPartyLargerThanTheTable() {
        createReservation(BODY.replace("\"partySize\":3", "\"partySize\":50")).statusCode(201)
                .body("partySize", equalTo(50));
    }

    @Test
    void oldCreateCutsAFractionalPartyToAWholeNumber() {
        createReservation(BODY.replace("\"partySize\":3", "\"partySize\":2.7")).statusCode(201)
                .body("partySize", equalTo(2));
    }

    @Test
    void oldCreateChecksNeitherNameLengthNorPhoneFormat() {
        createReservation(BODY.replace("Yaa Boateng", "n".repeat(101)).replace("0209988776", "+233 20 998 8776"))
                .statusCode(201)
                .body("phone", equalTo("+233 20 998 8776"));
    }

    @Test
    void oldCreateAcceptsADateInThePast() {
        createReservation(BODY.replace("2026-12-24", "2020-01-01")).statusCode(201)
                .body("date", equalTo("2020-01-01"));
    }

    @Test
    void cancelledReservationDisappearsFromTheOldRoutes() {
        api().delete("/api/reservations/1").then().statusCode(204);

        api().get("/api/reservations").then().statusCode(200).body("id", contains(2));
        api().get("/api/reservations?date=2026-12-12").then().statusCode(200).body("id", contains(2));
        api().delete("/api/reservations/1").then().statusCode(404);
        api().body(BODY).put("/api/reservations/1").then().statusCode(404);
    }

    @Test
    void tableWithReservationsCanBeDeletedAndTheReservationsStayReadable() {
        api().delete("/api/tables/2").then().statusCode(204);

        api().get("/api/reservations/1").then().statusCode(200).body("tableId", equalTo(2));
    }

    private ValidatableResponse createReservation(String body) {
        return api().body(body).post("/api/reservations").then();
    }

    private RequestSpecification api() {
        return given().port(port).contentType(ContentType.JSON);
    }
}
