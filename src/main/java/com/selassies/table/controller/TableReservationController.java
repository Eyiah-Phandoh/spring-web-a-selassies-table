package com.selassies.table.controller;

import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.dto.ReserveTableRequest;
import com.selassies.table.service.ReservationService;
import com.selassies.table.service.ReserveTableResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/tables/{tableId}/reservations")
public class TableReservationController {

    private final ReservationService service;

    public TableReservationController(ReservationService service) { this.service = service; }

    @Operation(summary = "Reserve a table, safely repeatable", description = """
            Send one new `Idempotency-Key` per booking and repeat it on every retry. A retry within 24 hours gets \
            the original `201` response back and never makes a second reservation. If the reservation has since \
            been cancelled, the retry gets `410`.""")
    @ApiResponse(responseCode = "201", description = "Reserved, or the original response to an earlier request with this key",
            useReturnTypeSchema = true,
            headers = {
                    @Header(name = "Location", description = "URL of the reservation", schema = @Schema(type = "string")),
                    @Header(name = "Idempotency-Replayed", description = "`true` on a replay, otherwise absent",
                            schema = @Schema(type = "string", allowableValues = "true"))})
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "409", ref = "#/components/responses/TableTaken")
    @ApiResponse(responseCode = "410", ref = "#/components/responses/Cancelled")
    @ApiResponse(responseCode = "422", ref = "#/components/responses/Unprocessable")
    @PostMapping
    public ResponseEntity<ReservationResponse> reserve(
            @PathVariable Long tableId,
            @Parameter(description = "Chosen by the client, unique to this booking", example = "example-booking-1")
            @RequestHeader("Idempotency-Key") @NotBlank @Size(min = 1, max = 255) String idempotencyKey,
            @Valid @RequestBody ReserveTableRequest request) {
        ReserveTableResult result = service.reserve(tableId, idempotencyKey, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/reservations/{id}").buildAndExpand(result.reservation().id()).toUri();
        ResponseEntity.BodyBuilder response = ResponseEntity.created(location);
        if (result.replayed()) {
            response.header("Idempotency-Replayed", "true");
        }
        return response.body(result.reservation());
    }
}
