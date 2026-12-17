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
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Tables 1 to 4 seat 2, 4, 4 and 6. The sample reservations are on another day.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AvailabilityApiTest {

    private static final String DAY = "2026-12-24";

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock testClock() { return new MutableClock("2026-12-01T09:00:00Z"); }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void listsFreeTablesInTheExistingTableRepresentation() throws Exception {
        available(DAY, "19:30", "6")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id":4,"label":"T4","seats":6,"area":"Terrace"}]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void listsTheSmallestSuitableTableFirst() throws Exception {
        mockMvc.perform(post("/api/tables").contentType(MediaType.APPLICATION_JSON)
                .content("{\"label\":\"T5\",\"seats\":3,\"area\":\"Window\"}")).andExpect(status().isCreated());

        available(DAY, "19:30", "3").andExpect(jsonPath("$[*].id", contains(5, 2, 3, 4)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"17:31", "19:30", "21:29"})
    void leavesOutATableThatIsTakenForAnOverlappingSeating(String time) throws Exception {
        reserve(3, "retry-test-a", 3).andExpect(status().isCreated());

        available(DAY, time, "3").andExpect(jsonPath("$[*].id", contains(2, 4)));
    }

    @Test
    void countsReservationsFromTheExistingRouteAndFreesThemOnCancel() throws Exception {
        available("2026-12-12", "19:00", "3").andExpect(jsonPath("$[*].id", contains(3, 4)));

        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        available("2026-12-12", "19:00", "3").andExpect(jsonPath("$[*].id", contains(2, 3, 4)));
    }

    @Test
    void nothingSuitableIsAnEmptyListNotAnError() throws Exception {
        available(DAY, "19:30", "7").andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
    }

    @Test
    void agreesWithWhatCanActuallyBeReserved() throws Exception {
        reserve(2, "retry-test-taken", 2).andExpect(status().isCreated());
        for (int partySize = 1; partySize <= 7; partySize++) {
            String listed = available(DAY, "19:30", String.valueOf(partySize)).andReturn().getResponse().getContentAsString();
            for (int table = 1; table <= 4; table++) {
                var attempt = reserve(table, "retry-test-" + partySize + "-" + table, partySize).andReturn().getResponse();

                assertThat(attempt.getStatus() == 201)
                        .as("table %d for a party of %d", table, partySize)
                        .isEqualTo(listed.contains("\"id\":" + table + ","));
                if (attempt.getStatus() == 201) {
                    String location = attempt.getHeader("Location");
                    mockMvc.perform(delete(location)).andExpect(status().isNoContent());
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "2026-11-30, 19:30,       3,     date",
            "2026-12-01, 08:59,       3,     time",
            "24/12/2026, 19:30,       3,     date",
            "2026-12-24, half past 7, 3,     time",
            "2026-12-24, 19:30,       0,     partySize",
            "2026-12-24, 19:30,       three, partySize"})
    void invalidInputIsNamed(String date, String time, String partySize, String field) throws Exception {
        available(date, time, partySize)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request"))
                .andExpect(jsonPath("$.fields", aMapWithSize(1)))
                .andExpect(jsonPath("$.fields." + field).isNotEmpty());
    }

    @Test
    void everyMissingInputIsNamed() throws Exception {
        mockMvc.perform(get("/api/availability"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields", aMapWithSize(3)))
                .andExpect(jsonPath("$.fields.date").exists())
                .andExpect(jsonPath("$.fields.time").exists())
                .andExpect(jsonPath("$.fields.partySize").exists());
    }

    private ResultActions available(String date, String time, String partySize) throws Exception {
        return mockMvc.perform(get("/api/availability")
                .param("date", date).param("time", time).param("partySize", partySize));
    }

    private ResultActions reserve(int table, String key, int partySize) throws Exception {
        return mockMvc.perform(post("/api/tables/{id}/reservations", table)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"date":"2026-12-24","time":"19:30","partySize":%d,
                         "guestName":"Yaa Boateng","phone":"0209988776"}
                        """.formatted(partySize)));
    }
}
