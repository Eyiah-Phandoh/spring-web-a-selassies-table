# Design rationale

The contract itself is in the [API design note](api-design.md). This document explains the
choices behind it.

## What the business needed

A diner's app times out and retries, and the restaurant ends up with two reservations. The
first attempt usually worked; only the reply was lost. So the API has to do two things:
never book twice, and tell the diner that the first attempt succeeded.

## Why an idempotency key

| Option | Two bookings? | What the diner is told after a retry |
| --- | --- | --- |
| Conflict check only | No | "Table taken", although the booking is theirs |
| Match on the details | No | Correct, until someone cancels and deliberately rebooks |
| `PUT` with a client-chosen id | No | Correct, but ids are numbers issued by the server today |
| **`Idempotency-Key` header** | **No** | **Their booking is confirmed** |

Only the client knows whether a request is a retry or a new booking. The key is how it says so.

- **It is required.** If it were optional, a client that forgot it would lose the protection
  without any sign of it.
- **The conflict check stays as a second defence.** A client that wrongly changes its key on
  a retry gets `409`, not a second booking.
- **Only successes are remembered.** After a `409` the slot may be freed, so the same request
  deserves a fresh answer.
- **A replay confirms only a booking that still stands.** After a cancellation it gets
  `409` with the code `BOOKING_CANCELLED`: nothing is booked again, and the diner is not sent a confirmation, with a dead `Location`,
  for a table they no longer have. After a change it gets the booking as it
  stands now. Repeating the original response would be simpler to describe, but the app shows
  the body, so the diner could be told 19:30 for a table booked at 20:00.
- **Keys last 24 hours.** That is far longer than an app keeps retrying, and it stops keys
  piling up for ever.

The key check, the booking rules and the save run under one lock in `ReservationService`. Two
copies arriving together cannot both pass the check: the second waits, then gets the replay.
The lock covers all tables because a `PUT` can move a booking between tables and one key can
arrive for two tables at once.

## Why these status codes

Each status tells the client to do something different.

| Status | Why this one |
| --- | --- |
| `201` + `Location` | A reservation was created, and this is where it lives |
| `201` on a replay | The client asked for a booking and has one, so its success path needs no special case. `Idempotency-Replayed` is there for logs and support. |
| `400` | The request is wrong in itself, and `fields` says where |
| `404` | The table does not exist |
| `409` `TABLE_TAKEN` | The request is fine but the table is taken. Another time or table may work. |
| `409` `BOOKING_CANCELLED` | The key's booking was made and then cancelled, so confirming it with `201` would be false. `410` was considered, but it says that the address itself is gone, and this one still takes bookings. |
| `422` `PARTY_TOO_LARGE` | The request is well formed, but this table can never seat the party |
| `422` `KEY_REUSED` | A bug in the client. It must not look like "table taken", which a diner would act on. |

Where two errors share a status, a `code` tells them apart. Without it a client would have to
read field names or message text, and rewording a message could break it. `400` and `404` have
no code: the old routes share those bodies, and the booking app would see the extra field.

## Why strict input on the new route

A confirmation for the wrong thing is worse than an error. If the body names one table and the
path another, or a party of `2.7` is cut to 2, the API would be guessing what the diner meant.
Both get a `400` that names the field. Phone numbers must be 10 digits starting with 02 or 05, so
that the restaurant can call the diner back. These rules apply only to the new route: the old one
still cuts `2.7` to 2 and takes any phone number, because changing that could break the booking app.

## Keeping the existing endpoints safe

Routes, requests and success responses are unchanged, and `LegacyContractTest` pins the details
the original tests did not check.

There is one deliberate change: the old `POST` and `PUT` return `409` `TABLE_TAKEN` instead of
double-booking. Double bookings are the problem the owner asked to have solved, and the new
route's promise would be empty if an old one could still book over it.

**What the booking app will notice:** a `409` where it used to get a success, and only when the
table really is taken. It should show that as "table taken". The app already has to handle
refusals, since these routes return `400` and `404` today. A retry through the old `POST` also
gets `409`, because that route takes no key, so moving the app to the new route is what gives
diners their confirmation back.

Old routes keep their looser rules, such as accepting a party larger than the table. The
booking app may rely on them, and changing them was not asked for.

### How this decision changed

The commit history shows the old routes' `409` arriving, becoming optional and becoming permanent
again. That was a decision being reconsidered, not a defect in the clash check, which was complete
from the start.

| Commit | Decision |
| --- | --- |
| `e304979` | Every route refuses a double booking, as the design review asked |
| `c84c908` | A later review preferred not to change the old routes outright, so refusing became a setting, off by default |
| `42feb51` | The setting was removed, because while it was off the owner's problem was still there |

The commits are kept as they are because `main` is shared and its history is not rewritten.

## History

A disputed booking can be reconstructed because the repository saves each change together with
its history entry, holding the old and new values. No code path can save one without the other,
whichever route is used. Cancelling marks the reservation instead of deleting it.

## How the waitlist fits in

A waitlist entry has a queue position and no table, so it is a new resource with its own
service, not a new kind of reservation.

| Added for the waitlist | Unchanged |
| --- | --- |
| `/api/waitlist-entries`, with its own controller, service and repository | Every reservation route, request and status |
| A public reserve method in `ReservationService` without a key | The booking rules, the lock and the history |
| A notification when a cancellation or change frees a table | How cancelling behaves for the booking app |

The reserve rules are already separate from the key handling, so that method only has to take
the lock and call them. An offer then gets the same checks as any diner: if someone books the
table first, the offer is refused as taken and the entry stays in the queue. An empty
availability list is the natural point for the app to offer the waitlist.

None of this is built, because its rules, such as how long an offer stands, are not known yet.

## The improvement: availability

`GET /api/availability` lists the free tables that fit a party at a given time.

- **For the diner:** they choose from tables they can have, instead of trying one after
  another and being refused.
- **For the restaurant:** the smallest suitable table comes first, so a couple is not steered
  to the table for six.
- **For the app's developers:** one request replaces downloading every reservation and
  repeating the overlap rule in the app, where it could drift from the real one.

It uses the same checks as reserving, and a test confirms that the two agree. It holds nothing:
a table can be taken a moment later, and only the `POST` decides.

## Known limits

- **Storage is in memory,** as in the starter. A restart loses bookings, history and keys, so
  the owner's "history is never lost" holds only while the app runs. Going live needs a
  database.
- **Lookups scan every booking.** Listing one date, checking for a clash and finding free tables all
  read the whole store. That is fine for one restaurant in memory, but the cost grows with every booking
  ever made. A database would use an index on table, date and time for all three.
- **The lock protects one running instance.** With a database, a unique constraint on the key
  and an overlap check inside the transaction would take its place.
- **A retry more than 24 hours later is a new request.** If the booking was cancelled and the
  slot is free, it would book again.
- **There is no login.** Anyone who can reach the history route can read guest names and phone
  numbers. It must be limited to staff before going live.
- **Two values are assumptions** for the owner to confirm: the 2-hour seating and the
  `Africa/Accra` time zone. Both are settings.
