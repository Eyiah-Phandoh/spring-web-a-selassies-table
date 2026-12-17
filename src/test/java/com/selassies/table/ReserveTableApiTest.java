package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// The contract of the reserve route: every status in the design note.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReserveTableApiTest {

    private static final String BODY = """
            {"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;
    private static final String RESERVATION = """
            {"id":3,"tableId":3,"date":"2026-12-24","time":"19:30:00","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock testClock() { return new MutableClock("2026-12-20T09:00:00Z"); }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void reservesATable() throws Exception {
        reserve(3, "retry-test-a", BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/reservations/3"))
                .andExpect(header().doesNotExist("Idempotency-Replayed"))
                .andExpect(content().json(RESERVATION, JsonCompareMode.STRICT));
    }

    @Test
    void retryGetsTheSameResponseMarkedAsAReplay() throws Exception {
        reserve(3, "retry-test-a", BODY).andExpect(status().isCreated());

        reserve(3, "retry-test-a", BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/reservations/3"))
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(content().json(RESERVATION, JsonCompareMode.STRICT));
        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void retryAfterACancelIsRefusedUntilANewKeyIsUsed() throws Exception {
        reserve(3, "retry-test-a", BODY).andExpect(status().isCreated());
        mockMvc.perform(delete("/api/reservations/3")).andExpect(status().isNoContent());

        for (int retry = 0; retry < 2; retry++) {
            reserve(3, "retry-test-a", BODY)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("BOOKING_CANCELLED"))
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(jsonPath("$.message")
                            .value("Reservation 3 was cancelled. Use a new Idempotency-Key to book again."))
                    .andExpect(jsonPath("$.fields", aMapWithSize(0)));
        }
        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(2));
        reserve(3, "retry-test-b", BODY).andExpect(status().isCreated());
    }

    @Test
    void retryAfterAChangeConfirmsTheChangedReservation() throws Exception {
        reserve(3, "retry-test-a", BODY).andExpect(status().isCreated());
        mockMvc.perform(put("/api/reservations/3").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("{", "{\"tableId\":3,").replace("19:30", "20:00")
                                .replace("\"partySize\":3", "\"partySize\":4")))
                .andExpect(status().isOk());

        MockHttpServletResponse retry = reserve(3, "retry-test-a", BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.time").value("20:00:00"))
                .andExpect(jsonPath("$.partySize").value(4))
                .andReturn().getResponse();
        mockMvc.perform(get(retry.getHeader("Location")))
                .andExpect(status().isOk())
                .andExpect(content().json(retry.getContentAsString(), JsonCompareMode.STRICT));
    }

    @Test
    void reservationIsSharedWithTheExistingRoutes() throws Exception {
        reserve(3, "retry-test-a", BODY).andExpect(status().isCreated());

        mockMvc.perform(get("/api/reservations/3"))
                .andExpect(status().isOk())
                .andExpect(content().json(RESERVATION, JsonCompareMode.STRICT));
        mockMvc.perform(delete("/api/reservations/3")).andExpect(status().isNoContent());
        reserve(3, "retry-test-b", BODY).andExpect(status().isCreated());
    }

    @Test
    void tableInTheBodyMustMatchThePath() throws Exception {
        expectInvalid("tableId", reserve(3, "retry-test-a", BODY.replace("{", "{\"tableId\":4,")));
        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(2));

        // The refused request left its key unused, and repeating the table makes no difference to a retry.
        reserve(3, "retry-test-a", BODY.replace("{", "{\"tableId\":3,"))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotency-Replayed"))
                .andExpect(jsonPath("$.tableId").value(3));
        reserve(3, "retry-test-a", BODY)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.7", "3.0", "\"3\"", "true", "99999999999999999999"})
    void onlyWholeNumbersAreAccepted(String value) throws Exception {
        expectInvalid("partySize", reserve(3, "retry-test-a", BODY.replace("\"partySize\":3", "\"partySize\":" + value)));
        expectInvalid("tableId", reserve(3, "retry-test-a", BODY.replace("{", "{\"tableId\":" + value + ",")));
    }

    @Test
    void takenTableIsAConflict() throws Exception {
        reserve(3, "retry-test-a", BODY).andExpect(status().isCreated());

        reserve(3, "retry-test-b", BODY.replace("19:30", "21:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"))
                .andExpect(jsonPath("$.message").value("Table 3 is already taken at 21:00 on 2026-12-24"))
                .andExpect(jsonPath("$.fields", aMapWithSize(0)));
    }

    @Test
    void unknownTableIsNotFound() throws Exception {
        reserve(99, "retry-test-a", BODY)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.message").value("Table 99 not found"));
    }

    @Test
    void partyLargerThanTheTableIsUnprocessable() throws Exception {
        reserve(1, "retry-test-a", BODY)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("PARTY_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value("A party of 3 is too large for this table, which seats 2."))
                .andExpect(jsonPath("$.fields.partySize").value("must be at most 2 for this table"));
    }

    @Test
    void keyReusedForADifferentRequestIsUnprocessable() throws Exception {
        reserve(3, "retry-test-a", BODY).andExpect(status().isCreated());

        reserve(3, "retry-test-a", BODY.replace("19:30", "12:00"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("KEY_REUSED"))
                .andExpect(jsonPath("$.message").value("This Idempotency-Key was already used for a different request. "
                        + "Use a new key for a new booking."))
                .andExpect(jsonPath("$.fields['Idempotency-Key']").value("was already used for a different request"));
    }

    @Test
    void missingKeyIsRefused() throws Exception {
        expectInvalid("Idempotency-Key", mockMvc.perform(post("/api/tables/3/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(BODY)));
    }

    @Test
    void blankOrOversizedKeyIsRefused() throws Exception {
        expectInvalid("Idempotency-Key", reserve(3, "  ", BODY));
        expectInvalid("Idempotency-Key", reserve(3, "k".repeat(256), BODY));
        reserve(3, "k".repeat(255), BODY).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-24,  2026-12-19,   date",
            "2026-12-24,  24/12/2026,   date",
            "19:30,       half past 7,  time",
            "3,           0,            partySize",
            "Yaa Boateng, '   ',        guestName",
            "0209988776,  '',           phone"})
    void invalidFieldIsNamed(String valid, String invalid, String field) throws Exception {
        String body = field.equals("partySize")
                ? BODY.replace("\"partySize\":3", "\"partySize\":" + invalid)
                : BODY.replace("\"" + valid + "\"", "\"" + invalid + "\"");

        expectInvalid(field, reserve(3, "retry-test-a", body));
    }

    @Test
    void namesHaveALengthLimit() throws Exception {
        expectInvalid("guestName", reserve(3, "retry-test-a", BODY.replace("Yaa Boateng", "n".repeat(101))));

        // Surrounding spaces are trimmed first, so they do not count.
        reserve(3, "retry-test-a", BODY.replace("Yaa Boateng", " " + "n".repeat(100) + " "))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Yaa\\nBoateng", "Yaa\\r\\nBoateng", "Yaa\\tBoateng", "Yaa\\u0000Boateng",
            "Yaa\\u001b[31m", "Yaa\\u0085Boateng", "Yaa\\u2028Boateng"})
    void namesWithControlCharactersAreRefused(String name) throws Exception {
        expectInvalid("guestName", reserve(3, "retry-test-a", BODY.replace("Yaa Boateng", name))
                .andExpect(jsonPath("$.fields.guestName").value("must not contain control characters")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Nana Ama O'Brien-Mensah", "Kɔfi Ɛsi", "李雷", "José"})
    void ordinaryNamesInAnyScriptAreAccepted(String name) throws Exception {
        reserve(3, "retry-test-a", BODY.replace("Yaa Boateng", name))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guestName").value(name));
    }

    @Test
    void keysMayUseOnlySafeCharacters() throws Exception {
        for (String key : List.of("two words", "\"quoted\"", "clé", "a/b", "a;b", "a\tb")) {
            expectInvalid("Idempotency-Key", reserve(3, key, BODY));
        }
        reserve(3, UUID.randomUUID().toString(), BODY).andExpect(status().isCreated());
        reserve(4, "Az09._:-", BODY).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0209988776", "0509988776", " 0209988776 "})
    void tenDigitPhonesStartingWith02Or05AreAccepted(String phone) throws Exception {
        reserve(3, "retry-test-a", BODY.replace("0209988776", phone))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").value(phone.strip()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"020998877", "02099887766", "0309988776", "2099887760", "+233209988776",
            "020 998 8776", "020998877a", "hello", ""})
    void otherPhonesAreRefused(String phone) throws Exception {
        expectInvalid("phone", reserve(3, "retry-test-a", BODY.replace("0209988776", phone))
                .andExpect(jsonPath("$.fields.phone").value("must be 10 digits starting with 02 or 05")));
    }

    @Test
    void everyMissingFieldIsNamed() throws Exception {
        reserve(3, "retry-test-a", "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andExpect(jsonPath("$.fields", aMapWithSize(5)))
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.fields.time").exists())
                .andExpect(jsonPath("$.fields.partySize").exists())
                .andExpect(jsonPath("$.fields.guestName").exists())
                .andExpect(jsonPath("$.fields.phone").exists());
    }

    @Test
    void malformedOrMissingBodyIsRefused() throws Exception {
        expectInvalid("body", reserve(3, "retry-test-a", "{not json"));
        expectInvalid("body", reserve(3, "retry-test-a", ""));
    }

    @Test
    void nonNumericIdsAreRefused() throws Exception {
        expectInvalid("tableId", mockMvc.perform(post("/api/tables/window/reservations")
                .header("Idempotency-Key", "retry-test-a").contentType(MediaType.APPLICATION_JSON).content(BODY)));
        expectInvalid("id", mockMvc.perform(get("/api/reservations/abc/history")));
    }

    private ResultActions reserve(long tableId, String key, String body) throws Exception {
        return mockMvc.perform(post("/api/tables/{tableId}/reservations", tableId)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectInvalid(String field, ResultActions response) throws Exception {
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andExpect(jsonPath("$.fields", aMapWithSize(1)))
                .andExpect(jsonPath("$.fields['" + field + "']").isNotEmpty());
    }
}
