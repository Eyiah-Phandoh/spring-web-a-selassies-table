package com.selassies.table;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// What the booking app sees on the existing routes when a table is taken.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReservationConflictApiTest {

    // Sample reservation 1 holds table 2 at 19:00 on this date.
    private static final String CLASHING_BODY = """
            {"tableId":2,"date":"2026-12-12","time":"20:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void creatingOnATakenTableIsAConflict() throws Exception {
        send(post("/api/reservations"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"))
                .andExpect(jsonPath("$.message").value("Table 2 is already taken at 20:30 on 2026-12-12"))
                .andExpect(jsonPath("$.fields").isEmpty());

        mockMvc.perform(get("/api/reservations")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void movingOntoATakenTableIsAConflictAndChangesNothing() throws Exception {
        send(put("/api/reservations/2")).andExpect(status().isConflict());

        mockMvc.perform(get("/api/reservations/2"))
                .andExpect(jsonPath("$.tableId").value(1))
                .andExpect(jsonPath("$.guestName").value("Kofi Mensah"));
        mockMvc.perform(get("/api/reservations/2/history")).andExpect(jsonPath("$.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"19:00", "20:30"})
    void changingAReservationWithinItsOwnSlotIsNotAConflict(String time) throws Exception {
        mockMvc.perform(put("/api/reservations/1").contentType(MediaType.APPLICATION_JSON)
                        .content(CLASHING_BODY.replace("20:30", time)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));

        mockMvc.perform(get("/api/reservations/1"))
                .andExpect(jsonPath("$.time").value(time + ":00"))
                .andExpect(jsonPath("$.guestName").value("Yaa Boateng"));
    }

    @Test
    void changingACancelledReservationIsNotFoundAndLeavesTheSlotFree() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        send(put("/api/reservations/1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Reservation 1 not found"));

        mockMvc.perform(get("/api/reservations/1/history"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].action").value("CANCELLED"));
        send(post("/api/reservations")).andExpect(status().isCreated());
    }

    @Test
    void oldAndNewRoutesRefuseATableTakenThroughTheOther() throws Exception {
        String day = LocalDate.now().plusDays(30).toString();
        String other = LocalDate.now().plusDays(60).toString();

        reserve("route-test-a", day).andExpect(status().isCreated());
        oldCreate(day).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TABLE_TAKEN"));

        oldCreate(other).andExpect(status().isCreated());
        reserve("route-test-b", other).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TABLE_TAKEN"));
    }

    private ResultActions oldCreate(String day) throws Exception {
        return mockMvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                .content(CLASHING_BODY.replace("2026-12-12", day)));
    }

    private ResultActions reserve(String key, String day) throws Exception {
        return mockMvc.perform(post("/api/tables/2/reservations").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(CLASHING_BODY.replace("2026-12-12", day)));
    }

    @Test
    void cancellingFreesTheSlot() throws Exception {
        mockMvc.perform(delete("/api/reservations/1")).andExpect(status().isNoContent());

        send(post("/api/reservations")).andExpect(status().isCreated());
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(CLASHING_BODY));
    }
}
