package com.selassies.table.controller;

import com.selassies.table.dto.ReservationHistoryResponse;
import com.selassies.table.service.ReservationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reservations/{id}/history")
public class ReservationHistoryController {

    private final ReservationService service;

    public ReservationHistoryController(ReservationService service) { this.service = service; }

    @GetMapping
    public List<ReservationHistoryResponse> history(@PathVariable Long id) { return service.history(id); }
}
