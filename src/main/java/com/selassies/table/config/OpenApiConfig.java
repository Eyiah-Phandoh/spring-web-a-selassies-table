package com.selassies.table.config;

import com.selassies.table.web.GlobalExceptionHandler.ApiError;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Set;

/** Describes the API as a whole, and the error responses that its routes share. */
@Configuration
public class OpenApiConfig {

    private static final String API_ERROR = "#/components/schemas/ApiError";
    private static final String UNREADABLE_REQUEST_ERROR = "#/components/schemas/UnreadableRequestError";

    @Bean
    public OpenAPI openApi() {
        Components components = new Components()
                .addSchemas("UnreadableRequestError", unreadableRequestError())
                .addResponses("InvalidRequest", error("An input is missing or invalid. `fields` names each one at fault.",
                        ref(API_ERROR)))
                .addResponses("InvalidOrUnreadableRequest", error("A field is invalid (`ApiError`), or the JSON or the id "
                                + "could not be read (`UnreadableRequestError`).",
                        new Schema<>().oneOf(List.of(ref(API_ERROR), ref(UNREADABLE_REQUEST_ERROR)))))
                .addResponses("UnreadableRequest", error("The id or date could not be read.", ref(UNREADABLE_REQUEST_ERROR)))
                .addResponses("NotFound", error("Nothing exists with that id.", ref(API_ERROR)))
                .addResponses("TableTakenOrBookingCancelled", error("`TABLE_TAKEN`: the table is already reserved for an "
                        + "overlapping seating. Choose another table or time. `BOOKING_CANCELLED`: an earlier request with "
                        + "this key made a reservation that has since been cancelled. Use a new key to book again.",
                        ref(API_ERROR)))
                .addResponses("TableTakenIfRefused", error("`TABLE_TAKEN`: the table is already reserved for an overlapping seating. Returned "
                        + "only when `reservations.refuse-clashes-on-old-routes` is on. It is off by default, and the "
                        + "table is then double-booked.", ref(API_ERROR)))
                .addResponses("Unprocessable", error("`PARTY_TOO_LARGE`: the party is larger than the table. "
                        + "`KEY_REUSED`: the key was already used for a different request.", ref(API_ERROR)));
        return new OpenAPI()
                .info(new Info().title("Selassie's Table API").version("1.0.0")
                        .description("Tables, availability and reservations. To reserve a table safely over an unreliable "
                                + "connection, use `POST /api/tables/{tableId}/reservations` with an `Idempotency-Key`."))
                .servers(List.of(new Server().url("/")))
                .components(components);
    }

    /** The framework's own error body, which the older routes return when a request cannot be read. */
    private static Schema<?> unreadableRequestError() {
        return new ObjectSchema()
                .addProperty("timestamp", new DateTimeSchema())
                .addProperty("status", new IntegerSchema())
                .addProperty("error", new StringSchema())
                .addProperty("path", new StringSchema())
                .required(List.of("timestamp", "status", "error", "path"));
    }

    /** Runs once springdoc has built its own schemas, which it cannot do correctly for these two. */
    @Bean
    public OpenApiCustomizer schemaCorrections() {
        return api -> {
            Components components = api.getComponents();
            // Listing the required fields is what lets a client tell the two error bodies apart.
            ModelConverters.getInstance(true).read(ApiError.class).forEach(components::addSchemas);
            components.getSchemas().get("ApiError")
                    .required(List.of("timestamp", "status", "error", "message", "fields"));
            // An annotation cannot say that a nested object may be null.
            components.getSchemas().get("ReservationHistoryResponse")
                    .addProperty("before", reservationOrNull("Old values. Null when the reservation was created."))
                    .addProperty("after", reservationOrNull("New values. Null when the reservation was cancelled."));
        };
    }

    private static Schema<?> reservationOrNull(String description) {
        return new JsonSchema().description(description)
                .anyOf(List.of(ref("#/components/schemas/ReservationResponse"), new JsonSchema().types(Set.of("null"))));
    }

    private static Schema<?> ref(String name) { return new Schema<>().$ref(name); }

    private static ApiResponse error(String description, Schema<?> body) {
        return new ApiResponse().description(description)
                .content(new Content().addMediaType("application/json", new MediaType().schema(body)));
    }
}
