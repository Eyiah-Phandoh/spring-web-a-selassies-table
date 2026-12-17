package com.selassies.table;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// The published contract. The statuses listed here are the ones the other API tests observe.
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiContractTest {

    private static final Path PUBLISHED = Path.of("docs", "openapi.yaml");

    @Autowired
    private MockMvc mockMvc;

    private String spec;
    private Map<String, Map<String, Object>> paths;

    @BeforeEach
    void readSpec() throws Exception {
        spec = fetch("/v3/api-docs");
        paths = JsonPath.read(spec, "$.paths");
    }

    @ParameterizedTest
    @CsvSource({
            "get,    /api/tables,                        list,         200",
            "post,   /api/tables,                        create,       201 400",
            "get,    /api/tables/{id},                   get,          200 400 404",
            "put,    /api/tables/{id},                   update,       200 400 404",
            "delete, /api/tables/{id},                   delete,       204 400 404",
            "get,    /api/reservations,                  list_1,       200 400",
            "post,   /api/reservations,                  create_1,     201 400 404 409",
            "get,    /api/reservations/{id},             get_1,        200 400 404",
            "put,    /api/reservations/{id},             update_1,     200 400 404 409",
            "delete, /api/reservations/{id},             delete_1,     204 400 404",
            "get,    /api/reservations/{id}/history,     history,      200 400 404",
            "post,   /api/tables/{tableId}/reservations, reserve,      201 400 404 409 422",
            "get,    /api/availability,                  availability, 200 400"})
    void operationKeepsItsIdAndListsItsStatuses(String method, String path, String operationId, String statuses) {
        Map<String, Object> operation = operation(method, path);

        assertThat(operation.get("operationId")).isEqualTo(operationId);
        assertThat(responses(operation).keySet()).containsExactlyInAnyOrder(statuses.split(" "));
    }

    @Test
    void noRouteIsMissingFromTheListAbove() {
        assertThat(paths.values().stream().mapToInt(Map::size).sum()).isEqualTo(13);
    }

    @ParameterizedTest
    @CsvSource({
            "post, /api/tables/{tableId}/reservations, 400, ApiError",
            "post, /api/tables/{tableId}/reservations, 404, ApiError",
            "post, /api/tables/{tableId}/reservations, 409, ApiError",
            "post, /api/tables/{tableId}/reservations, 422, ApiError",
            "get,  /api/reservations/{id}/history,     400, ApiError",
            "get,  /api/availability,                  400, ApiError",
            "post, /api/reservations,                  409, ApiError",
            "post, /api/reservations,                  400, ApiError UnreadableRequestError",
            "get,  /api/reservations/{id},             400, UnreadableRequestError",
            "get,  /api/reservations/{id},             404, ApiError"})
    void errorPointsToTheBodyItReallyHas(String method, String path, String status, String schemas) {
        String response = JsonPath.read(responses(operation(method, path)), "$['" + status + "']['$ref']");
        Object body = JsonPath.read(spec, "$.components.responses." + response.substring(response.lastIndexOf('/') + 1));

        assertThat(JsonPath.<List<String>>read(body, "$..['$ref']"))
                .containsExactlyInAnyOrder(Stream.of(schemas.split(" "))
                        .map(name -> "#/components/schemas/" + name).toArray(String[]::new));
    }

    @Test
    void errorCodesAreListedAndOptional() {
        Map<String, Object> apiError = JsonPath.read(spec, "$.components.schemas.ApiError");

        assertThat(JsonPath.<List<String>>read(apiError, "$.properties.code.enum"))
                .containsExactlyInAnyOrder("TABLE_TAKEN", "BOOKING_CANCELLED", "PARTY_TOO_LARGE", "KEY_REUSED");
        assertThat(JsonPath.<List<String>>read(apiError, "$.required")).doesNotContain("code");
    }

    @Test
    void looserRulesOfTheOldRoutesAreDocumented() {
        Map<String, Object> newRoute = JsonPath.read(spec, "$.components.schemas.ReserveTableRequest.properties");
        Map<String, Object> oldRoutes = JsonPath.read(spec, "$.components.schemas.ReservationRequest.properties");

        for (String field : List.of("guestName", "phone")) {
            assertThat(JsonPath.<Map<String, Object>>read(newRoute, "$." + field)).containsKey("pattern");
            assertThat(JsonPath.<Map<String, Object>>read(oldRoutes, "$." + field)).doesNotContainKey("pattern");
            assertThat(JsonPath.<String>read(oldRoutes, "$." + field + ".description"))
                    .contains("not checked on this route");
        }
    }

    @Test
    void reserveDocumentsItsHeaders() {
        Map<String, Object> reserve = operation("post", "/api/tables/{tableId}/reservations");

        assertThat(JsonPath.<List<Boolean>>read(reserve, "$.parameters[?(@.name == 'Idempotency-Key')].required"))
                .containsExactly(true);
        assertThat(JsonPath.<Map<String, Object>>read(reserve, "$.responses['201'].headers"))
                .containsOnlyKeys("Location", "Idempotency-Replayed");
    }

    @Test
    void publishedFileMatchesTheRunningApi() throws Exception {
        // Git may check the file out with Windows line endings.
        String published = Files.readString(PUBLISHED).replace("\r\n", "\n");

        assertThat(published)
                .as("%s is out of date: start the app and replace it with /v3/api-docs.yaml", PUBLISHED)
                .isEqualTo(fetch("/v3/api-docs.yaml"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> operation(String method, String path) {
        return (Map<String, Object>) paths.get(path).get(method);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> responses(Map<String, Object> operation) {
        return (Map<String, Object>) operation.get("responses");
    }

    private String fetch(String path) throws Exception {
        return mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
