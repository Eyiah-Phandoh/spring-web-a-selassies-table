package com.selassies.table;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Changes go through the existing routes, because those are what used to lose history.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationHistoryApiTest {

    private static final Instant START = Instant.parse("2026-12-01T09:00:00Z");
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(START);

    private static final String BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;
    private static final String CHANGED_BODY = BODY.replace("19:30", "20:00").replace("\"partySize\":3", "\"partySize\":4");

    @TestConfiguration
    static class ControlledClock {
        @Bean
        @Primary
        Clock testClock() {
            return new Clock() {
                @Override public Instant instant() { return NOW.get(); }
                @Override public ZoneId getZone() { return ZoneOffset.UTC; }
                @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void resetTime() { NOW.set(START); }

    @Test
    void cancelledReservationCanBeFullyReconstructed() throws Exception {
        send(post("/api/reservations"), BODY).andExpect(status().isCreated());
        NOW.set(Instant.parse("2026-12-02T10:00:00Z"));
        send(put("/api/reservations/3"), CHANGED_BODY).andExpect(status().isOk());
        NOW.set(Instant.parse("2026-12-03T11:00:00Z"));
        mockMvc.perform(delete("/api/reservations/3")).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/reservations/3")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/reservations/3/history"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"action":"CREATED","at":"2026-12-01T09:00:00Z","before":null,
                          "after":{"id":3,"tableId":3,"date":"2026-12-24","time":"19:30:00","partySize":3,
                                   "guestName":"Yaa Boateng","phone":"0209988776"}},
                         {"action":"CHANGED","at":"2026-12-02T10:00:00Z",
                          "before":{"id":3,"tableId":3,"date":"2026-12-24","time":"19:30:00","partySize":3,
                                    "guestName":"Yaa Boateng","phone":"0209988776"},
                          "after":{"id":3,"tableId":3,"date":"2026-12-24","time":"20:00:00","partySize":4,
                                   "guestName":"Yaa Boateng","phone":"0209988776"}},
                         {"action":"CANCELLED","at":"2026-12-03T11:00:00Z",
                          "before":{"id":3,"tableId":3,"date":"2026-12-24","time":"20:00:00","partySize":4,
                                    "guestName":"Yaa Boateng","phone":"0209988776"},
                          "after":null}]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void sampleReservationsHaveTheirOriginalValuesInHistory() throws Exception {
        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("CREATED"))
                .andExpect(jsonPath("$[0].after.guestName").value("Ama Owusu"));
    }

    @Test
    void refusedChangesAreNotRecorded() throws Exception {
        send(put("/api/reservations/1"), BODY.replace("\"tableId\":3", "\"tableId\":99"))
                .andExpect(status().isNotFound());
        send(put("/api/reservations/1"), "{\"partySize\":0}").andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/reservations/1/history")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void cancellingTwiceIsRecordedOnce() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNotFound());

        mockMvc.perform(get("/api/reservations/1/history")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void historyOfAnUnknownReservationIsNotFound() throws Exception {
        mockMvc.perform(get("/api/reservations/999/history"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Reservation 999 not found"));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
