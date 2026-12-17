package com.selassies.table.controller;

import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.ReservationService;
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
@RequestMapping("/api/availability")
public class AvailabilityController {

    private final ReservationService service;

    public AvailabilityController(ReservationService service) { this.service = service; }

    // Required through @NotNull, not by Spring, which would report only the first one missing.
    @GetMapping
    public List<TableResponse> availability(
            @RequestParam(required = false) @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime time,
            @RequestParam(required = false) @NotNull @Min(1) Integer partySize) {
        return service.findAvailableTables(date, time, partySize);
    }
}
