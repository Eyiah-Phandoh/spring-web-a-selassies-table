package com.selassies.table;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Every create route is called as a proxy would call it, with a query string that must not reach the link.
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LocationHeaderTest {

    private static final String RESERVATION = """
            {"tableId":3,"date":"2030-01-%d","time":"19:30","partySize":3,
             "guestName":"Yaa Boateng","phone":"0209988776"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void forwardedHeadersAreIgnoredByDefault() throws Exception {
        expectLinksStartingWith("http://localhost");
    }

    @Nested
    @TestPropertySource(properties = "server.forward-headers-strategy=framework")
    class BehindATrustedProxy {

        @Test
        void linksUseThePublicAddress() throws Exception {
            expectLinksStartingWith("https://book.example.com");
        }
    }

    private void expectLinksStartingWith(String address) throws Exception {
        expectLink("/api/tables", "{\"label\":\"T5\",\"seats\":8,\"area\":\"Patio\"}", address + "/api/tables/5");
        expectLink("/api/reservations", RESERVATION.formatted(15), address + "/api/reservations/3");
        expectLink("/api/tables/3/reservations", RESERVATION.formatted(16), address + "/api/reservations/4");
    }

    private void expectLink(String path, String body, String location) throws Exception {
        mockMvc.perform(post(path + "?source=app").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header("Idempotency-Key", "link-test")
                        .header("X-Forwarded-Proto", "https").header("X-Forwarded-Host", "book.example.com"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", location));
    }
}
