package com.selassies.table.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.time.LocalDate;
import java.time.LocalTime;

/** The path decides the table. A table id here is optional and only confirms it. */
public record ReserveTableRequest(
        @Schema(description = "Optional. If sent, it must match the table in the path.", example = "3")
        @JsonDeserialize(using = StrictLongDeserializer.class) Long tableId,
        @Schema(example = "2030-12-24") @NotNull LocalDate date,
        @Schema(description = "In the restaurant's time zone", example = "19:30") @NotNull LocalTime time,
        @Schema(example = "3") @JsonDeserialize(using = StrictIntegerDeserializer.class) @NotNull @Min(1) Integer partySize,
        @Schema(description = "Any script, without control characters or line breaks", example = "Yaa Boateng")
        @NotBlank @Size(min = 1, max = 100)
        @Pattern(regexp = "^[^\\u0000-\\u001F\\u007F-\\u009F\\u2028\\u2029]*$", message = "must not contain control characters")
        String guestName,
        @Schema(description = "10 digits, starting with 02 or 05", example = "0209988776")
        @NotNull @Pattern(regexp = "^0[25][0-9]{8}$", message = "must be 10 digits starting with 02 or 05")
        String phone) {

    /** Trims here so that validation, retry comparison and storage all see the same values. */
    public ReserveTableRequest {
        guestName = guestName == null ? null : guestName.strip();
        phone = phone == null ? null : phone.strip();
    }
}
