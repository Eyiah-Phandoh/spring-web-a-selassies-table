package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// The default setting: the old routes double-book as they always have, and the new one never does.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@ExtendWith(OutputCaptureExtension.class)
class OldRouteDoubleBookingTest {

    private static final String BODY = """
            {"tableId":3,"date":"2026-12-24","time":"19:30","partySize":3,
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
    void oldCreateDoubleBooksAndLogsItWithoutGuestDetails(CapturedOutput output) throws Exception {
        send(newRoute("retry-test-a")).andExpect(status().isCreated());
        assertThat(output).doesNotContain("double-booked");

        send(post("/api/reservations")).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(4));

        assertThat(output)
                .contains("Old route double-booked table 3 at 19:30 on 2026-12-24: reservation 4 overlaps [3]")
                .doesNotContain("Yaa Boateng", "0209988776");
    }

    @Test
    void oldUpdateDoubleBooksAndLogsIt(CapturedOutput output) throws Exception {
        send(newRoute("retry-test-a")).andExpect(status().isCreated());

        send(put("/api/reservations/1")).andExpect(status().isOk()).andExpect(jsonPath("$.tableId").value(3));

        assertThat(output).contains("reservation 1 overlaps [3]");
        mockMvc.perform(get("/api/reservations/1/history")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void newRouteStillRefusesATableTakenThroughAnOldOne() throws Exception {
        send(post("/api/reservations")).andExpect(status().isCreated());

        send(newRoute("retry-test-a")).andExpect(status().isConflict());
    }

    private static MockHttpServletRequestBuilder newRoute(String key) {
        return post("/api/tables/3/reservations").header("Idempotency-Key", key);
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(BODY));
    }
}
