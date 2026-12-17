package com.selassies.table.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

/** Has no table id, because the table comes from the path. */
public record ReserveTableRequest(
        @NotNull LocalDate date,
        @NotNull LocalTime time,
        @NotNull @Min(1) Integer partySize,
        @NotBlank String guestName,
        @NotBlank String phone) {

    /** Trims here so that validation, retry comparison and storage all see the same values. */
    public ReserveTableRequest {
        guestName = guestName == null ? null : guestName.strip();
        phone = phone == null ? null : phone.strip();
    }
}
