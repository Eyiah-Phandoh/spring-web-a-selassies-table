package com.selassies.table;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock that tests move by hand. */
class MutableClock extends Clock {

    private volatile Instant now;

    MutableClock(String start) { this.now = Instant.parse(start); }

    void advance(Duration by) { now = now.plus(by); }

    @Override
    public Instant instant() { return now; }

    @Override
    public ZoneId getZone() { return ZoneOffset.UTC; }

    @Override
    public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
}
