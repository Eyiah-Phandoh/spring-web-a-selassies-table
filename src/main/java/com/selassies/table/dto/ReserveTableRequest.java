package com.selassies.table.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.time.LocalDate;
import java.time.LocalTime;

/** The path decides the table. A table id here is optional and only confirms it. */
public record ReserveTableRequest(
        @Schema(description = "Optional. If sent, it must match the table in the path.", example = "3")
        @JsonDeserialize(using = WholeNumber.AsLong.class) Long tableId,
        @Schema(example = "2026-12-24") @NotNull LocalDate date,
        @Schema(description = "In the restaurant's time zone", example = "19:30") @NotNull LocalTime time,
        @Schema(example = "3") @JsonDeserialize(using = WholeNumber.AsInteger.class) @NotNull @Min(1) Integer partySize,
        @Schema(example = "Yaa Boateng") @NotBlank String guestName,
        @Schema(example = "0209988776") @NotBlank String phone) {

    /** Trims here so that validation, retry comparison and storage all see the same values. */
    public ReserveTableRequest {
        guestName = guestName == null ? null : guestName.strip();
        phone = phone == null ? null : phone.strip();
    }
}
