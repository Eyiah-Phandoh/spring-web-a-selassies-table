package com.selassies.table.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

/** Has no table id, because the table comes from the path. */
public record ReserveTableRequest(
        @Schema(example = "2026-12-24") @NotNull LocalDate date,
        @Schema(description = "In the restaurant's time zone", example = "19:30") @NotNull LocalTime time,
        @Schema(example = "3") @NotNull @Min(1) Integer partySize,
        @Schema(example = "Yaa Boateng") @NotBlank String guestName,
        @Schema(example = "0209988776") @NotBlank String phone) {

    /** Trims here so that validation, retry comparison and storage all see the same values. */
    public ReserveTableRequest {
        guestName = guestName == null ? null : guestName.strip();
        phone = phone == null ? null : phone.strip();
    }
}
