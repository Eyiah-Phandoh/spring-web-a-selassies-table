package com.selassies.table.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Objects;

public class Reservation {
    private final Long id;
    private final Long tableId;
    private final LocalDate date;
    private final LocalTime time;
    private final int partySize;
    private final String guestName;
    private final String phone;
    private final ReservationStatus status;

    public Reservation(Long id, Long tableId, LocalDate date, LocalTime time,
                       int partySize, String guestName, String phone) {
        this(id, tableId, date, time, partySize, guestName, phone, ReservationStatus.BOOKED);
    }

    private Reservation(Long id, Long tableId, LocalDate date, LocalTime time,
                        int partySize, String guestName, String phone, ReservationStatus status) {
        this.id = id;
        this.tableId = tableId;
        this.date = date;
        this.time = time;
        this.partySize = partySize;
        this.guestName = guestName;
        this.phone = phone;
        this.status = status;
    }

    public Reservation withId(Long newId) {
        return new Reservation(newId, tableId, date, time, partySize, guestName, phone, status);
    }

    public Reservation cancelled() {
        return new Reservation(id, tableId, date, time, partySize, guestName, phone, ReservationStatus.CANCELLED);
    }

    /** True if both ask for the same table, time, party and guest. Ignores id and status. */
    public boolean hasSameDetailsAs(Reservation other) {
        return Objects.equals(tableId, other.tableId)
                && Objects.equals(date, other.date)
                && Objects.equals(time, other.time)
                && partySize == other.partySize
                && Objects.equals(guestName, other.guestName)
                && Objects.equals(phone, other.phone);
    }

    public Long getId() { return id; }
    public Long getTableId() { return tableId; }
    public LocalDate getDate() { return date; }
    public LocalTime getTime() { return time; }
    public LocalDateTime getStart() { return date.atTime(time); }
    public int getPartySize() { return partySize; }
    public String getGuestName() { return guestName; }
    public String getPhone() { return phone; }
    public ReservationStatus getStatus() { return status; }
    public boolean isCancelled() { return status == ReservationStatus.CANCELLED; }
}
