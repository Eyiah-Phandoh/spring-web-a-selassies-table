package com.selassies.table.controller;

import com.selassies.table.dto.ReservationRequest;
import com.selassies.table.dto.ReservationResponse;
import com.selassies.table.service.ReservationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService service;

    public ReservationController(ReservationService service) { this.service = service; }

    @Operation(summary = "List reservations, optionally for one date")
    @ApiResponse(responseCode = "200", description = "Current reservations, without cancelled ones", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/UnreadableRequest")
    @GetMapping
    public List<ReservationResponse> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.list(date);
    }

    @Operation(summary = "Fetch one reservation")
    @ApiResponse(responseCode = "200", description = "The reservation", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/UnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @GetMapping("/{id}")
    public ReservationResponse get(@PathVariable Long id) { return service.get(id); }

    @Operation(summary = "Make a reservation, without retry protection", description = """
            A retry of a successful request gets `409`, because the first attempt already holds the table. \
            Use `POST /api/tables/{tableId}/reservations` to have retries recognised.""")
    @ApiResponse(responseCode = "201", description = "Reservation made", useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "URL of the new resource", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidOrUnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "409", ref = "#/components/responses/TableTaken")
    @PostMapping
    public ResponseEntity<ReservationResponse> create(@Valid @RequestBody ReservationRequest request) {
        ReservationResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/reservations/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Change a reservation")
    @ApiResponse(responseCode = "200", description = "The changed reservation", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidOrUnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "409", ref = "#/components/responses/TableTaken")
    @PutMapping("/{id}")
    public ReservationResponse update(@PathVariable Long id, @Valid @RequestBody ReservationRequest request) {
        return service.update(id, request);
    }

    @Operation(summary = "Cancel a reservation",
            description = "Frees the table. The reservation's history is kept and stays readable.")
    @ApiResponse(responseCode = "204", description = "Reservation cancelled")
    @ApiResponse(responseCode = "400", ref = "#/components/responses/UnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
