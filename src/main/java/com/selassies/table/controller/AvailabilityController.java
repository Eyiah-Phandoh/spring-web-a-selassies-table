package com.selassies.table.controller;

import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.ReservationService;
import com.selassies.table.web.ReportsInputErrors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@RestController
@ReportsInputErrors
@RequestMapping("/api/availability")
public class AvailabilityController {

    private final ReservationService service;

    public AvailabilityController(ReservationService service) { this.service = service; }

    @Operation(summary = "List the tables a party could reserve, smallest first", description = """
            Advisory only: it holds nothing, and a table can be taken a moment later. Only reserving decides.""")
    @ApiResponse(responseCode = "200", description = "Free tables that fit the party. Empty if there are none.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidRequest")
    // Required through @NotNull, not by Spring, which would report only the first one missing.
    @GetMapping
    public List<TableResponse> availability(
            @Parameter(example = "2030-12-24")
            @RequestParam(required = false) @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "In the restaurant's time zone", example = "19:30")
            @RequestParam(required = false) @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime time,
            @Parameter(example = "3")
            @RequestParam(required = false) @NotNull @Min(1) Integer partySize) {
        return service.findAvailableTables(date, time, partySize);
    }
}
