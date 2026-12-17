# API design note: reserve a table

Revision 4, after Design Check-in (API design review).

Adds a reservation route that is safe to retry. Existing endpoints keep their requests,
success responses and status codes, with one addition: the old `POST` and `PUT` now refuse
a clash with `409`.

## Endpoints

| Method and path | Purpose | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/tables/{tableId}/reservations` | Reserve a table | `201` + `Location` | `400`, `404`, `409`, `422` |
| `GET /api/reservations/{id}/history` | Every change to a reservation, even once cancelled | `200` | `400`, `404` |
| `GET /api/availability?date=&time=&partySize=` | Free tables that fit the party, smallest first | `200` (empty list if none) | `400` |

```http
POST /api/tables/3/reservations
Idempotency-Key: <uuid-generated-by-the-client>

{"date": "2030-12-24", "time": "19:30", "partySize": 3, "guestName": "Yaa Boateng", "phone": "0209988776"}
```

This route has its own request body. **The path decides the table.** A `tableId` in the body is
optional, and one that differs from the path gets `400`: booking either table could be wrong.
`partySize` and `tableId` must be whole numbers, so `2.7` is refused, not cut to 2.
Names are limited to 100 characters, without control characters or line breaks, and a phone number
must be 10 digits starting with 02 or 05. The old routes check neither, and the spec says so.
The response is the existing reservation representation,
and `Location` is the existing `/api/reservations/{id}`.

| Status | When | What the client should do |
| --- | --- | --- |
| `201` | Reserved, or a replay of an earlier success | Show the confirmation |
| `400` | Missing or invalid key or field, malformed JSON, time in the past | Correct the request |
| `404` | The table does not exist | Choose another table |
| `409` `TABLE_TAKEN` | The table is taken for an overlapping seating | Choose another table or time |
| `409` `BOOKING_CANCELLED` | A retry of a booking that has since been cancelled | Tell the diner; a new booking needs a new key |
| `422` `PARTY_TOO_LARGE` | The party is larger than the table | Choose a larger table |
| `422` `KEY_REUSED` | The key was already used for a different request | Fix the client: new booking, new key |

Errors keep the API's current shape (`timestamp`, `status`, `error`, `message`, `fields`). A `409`
or `422` adds a `code`, as listed above. **Clients should act on the `code`, not only the
status**: two errors share each of these statuses and need different reactions. Codes are part
of the contract and will not be renamed, while messages may be reworded. On a `400` or `422`,
`fields` names the input at fault. `400` and `404` have no `code`, because the old routes share
those bodies.

```json
{"timestamp": "2026-12-20T10:15:00Z", "status": 409, "error": "Conflict", "code": "BOOKING_CANCELLED",
 "message": "Reservation 3 was cancelled. Use a new Idempotency-Key to book again.", "fields": {}}
```

## When the same request arrives twice

The client creates one `Idempotency-Key` per booking and sends it on every retry. A key has up
to 255 characters, using only letters, digits and `-`, `_`, `.`, `:`, so a UUID is a good choice. The server stores the key with the request and the reservation it made.

| What arrives | Result |
| --- | --- |
| Same key, same request | `201` with the same `Location` and the reservation as it stands now, plus `Idempotency-Replayed: true` |
| Same key, different request | `422` `KEY_REUSED` |
| Different key, same table and overlapping time | `409` `TABLE_TAKEN` |
| Same key, after an earlier error | Evaluated afresh: nothing was created, and the slot may now be free |
| Same key, after the booking was changed | `201` with the changed details, so the diner never sees an out-of-date time |
| Same key, after the booking was cancelled | `409` `BOOKING_CANCELLED`; nothing is booked, and no cancelled booking is confirmed |
| Two copies at the same moment | The second waits for the first, then gets the replay |

**The same request** means the same table id from the path, date, time, party size, name and
phone. Names and phone numbers are trimmed at both ends before they are validated, compared
or stored. JSON formatting and field order do not matter. A retry is compared with
the original request even after the booking has changed, because that is what the client resends.

**Key lifetime.** A key lasts 24 hours from the booking (configurable). An expired key is
ignored from that moment, and an hourly cleanup deletes it. A later retry is a new request:
while the booking stands it gets `409` (or `400` once the time has passed), so there is still
no duplicate. If the booking was cancelled and the slot is free, it would make a new booking,
so clients must stop retrying within 24 hours.

**Failures release the key.** The key is stored only once the booking has been saved, so a
request that fails at any point leaves neither behind, and the client can retry with the same
key.

**Why a required key?** A `409` alone would stop the duplicate, but tell a diner whose
booking succeeded that the table is taken. Matching on details cannot tell a retry from
a deliberate rebooking. An optional key would fail silently when forgotten.

## What is locked

Every reservation write, old route or new, goes through the same service and holds the same
lock. For the new route, one hold of the lock covers, in order: key check, table exists, time
not in the past, party fits, no overlap, save with its history entry. The key comes first so
that a retry does not conflict with its own booking.

One lock per table would be enough for a single reservation. We use one lock for all tables
because a `PUT` can move a booking between tables, and one key can arrive for two tables at
once. The work is in memory and brief, so waiting is negligible.

## Seatings and time

- A seating lasts 2 hours (configurable). Two bookings on a table clash if their seatings
  overlap: 19:00 blocks 20:30, not 21:00.
- The window is computed on date and time together. A seating that crosses midnight belongs
  to the date it starts on and still blocks the table after midnight: 23:00 on the 24th
  blocks 23:30 that night and 00:30 on the 25th, not 01:00.
- "In the past" means the start is before the server's clock, read in the restaurant's time
  zone (configurable, default `Africa/Accra`), never the client's.

## History

| Action | Written when | `before` | `after` |
| --- | --- | --- | --- |
| `CREATED` | Either `POST` succeeds | `null` | New values |
| `CHANGED` | `PUT` succeeds | Old values | New values |
| `CANCELLED` | `DELETE` succeeds | Last values | `null` |

```json
[{"action": "CHANGED", "at": "2026-12-20T10:15:00Z",
  "before": {"id": 3, "tableId": 3, "date": "2030-12-24", "time": "19:30:00", "partySize": 3, "guestName": "Yaa Boateng", "phone": "0209988776"},
  "after": {"id": 3, "tableId": 3, "date": "2030-12-24", "time": "20:00:00", "partySize": 4, "guestName": "Yaa Boateng", "phone": "0209988776"}}]
```

Entries are listed oldest first and never edited or removed. **Cancelling keeps the
reservation**, marked as cancelled, and frees its slot. The old routes still hide it, so
`GET /api/reservations/{id}` returns `404` after a cancel as it does today, while its history
returns `200`. History is `404` only for an id that never existed.

## Availability

```json
[{"id": 3, "label": "T3", "seats": 4, "area": "Main floor"}]
```

These are existing table representations. **The list is advisory**: it holds nothing, and a
table can be taken a moment later. Only the `POST` decides.

## The existing routes

| Route | What changes |
| --- | --- |
| `POST /api/reservations` | A clash returns `409` `TABLE_TAKEN` instead of a double booking |
| `PUT /api/reservations/{id}` | Moving onto an occupied slot returns `409` `TABLE_TAKEN`; a booking never clashes with itself |
| `DELETE /api/reservations/{id}` | Same responses; the reservation and its history are kept |

They take no key, so a retried old `POST` gets `409` rather than a replay. The duplicate is
gone, but only the new route can tell the diner that the first attempt worked. Their other
rules stay as they are, so they still accept an oversized party or a past date.

## Waitlist

A separate resource and service. When a table frees up, it calls the reserve operation
inside the service, under the same lock and checks. The key belongs to the HTTP route, so the
waitlist needs none. This contract does not change.

## Test plan

| Case | Expected |
| --- | --- |
| `tableId` in the body differs from the path, or `partySize` is `2.7` | `400` naming the field; nothing is booked |
| Two threads, same key and request | One booking; both get the same `201`, one marked as a replay |
| Two threads, different keys, one slot | One `201`, one `409` |
| Retry after a cancel | `409` `BOOKING_CANCELLED`; the booking stays cancelled |
| Retry after a change | `201` with the changed time and party size, matching its `Location` |
| `PUT` onto the booking's own slot | `200`; it does not clash with itself |
| An old `PUT` and a new `POST` race for one slot | One winner; the other gets `409` and changes nothing |
| `PUT` on a cancelled booking | `404`; nothing is added to its history |
| 19:00 and 21:00 on one table | Both `201` |
| 23:00, then 23:30 and 00:30 the next day | `201`, then `409` and `409` |
| Retry after the key expires | `409` while the booking stands |
| The save fails, then the same key is retried | The retry succeeds |
| Old `POST` or `PUT` onto an occupied slot | `409`, nothing changed |
| Create, change and cancel through the old routes | Three history entries, still readable |
| Each `400`, `404` and `422` above | The status, with the `code` or named field where there is one |

## Known limits

- **Storage stays in memory**, as in the starter. Bookings, history and keys are lost on
  restart, and the lock covers one running instance. Production needs a database, with
  these rules enforced by a transaction and constraints.
- **History contains names and phone numbers**, and the API has no authentication. Restrict
  this route to staff before exposing it publicly.
- **The owner should confirm** the 2-hour seating and the time zone; the brief gives neither.
