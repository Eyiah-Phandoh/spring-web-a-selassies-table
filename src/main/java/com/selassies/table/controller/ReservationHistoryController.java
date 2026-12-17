package com.selassies.table.controller;

import com.selassies.table.dto.ReservationHistoryResponse;
import com.selassies.table.service.ReservationService;
import com.selassies.table.web.ReportsInputErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@ReportsInputErrors
@RequestMapping("/api/reservations/{id}/history")
public class ReservationHistoryController {

    private final ReservationService service;

    public ReservationHistoryController(ReservationService service) { this.service = service; }

    @Operation(summary = "List every change to a reservation, oldest first",
            description = "Still available after the reservation is cancelled.")
    @ApiResponse(responseCode = "200", description = "The reservation's changes", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @GetMapping
    public List<ReservationHistoryResponse> history(@PathVariable Long id) { return service.history(id); }
}
