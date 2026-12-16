# API design note: reserve a table

Adds a reservation route that is safe to retry. Existing endpoints keep their requests,
responses and status codes.

## Endpoints

| Method and path | Purpose | Success | Errors |
| --- | --- | --- | --- |
| `POST /api/tables/{tableId}/reservations` | Reserve a table | `201` + `Location` | `400`, `404`, `409`, `422` |
| `GET /api/reservations/{id}/history` | Every change to a reservation, even once cancelled | `200` | `400`, `404` |
| `GET /api/availability?date=&time=&partySize=` | Free tables that fit the party, smallest first | `200` (empty list if full) | `400` |

```http
POST /api/tables/3/reservations
Idempotency-Key: <uuid-generated-by-the-client>

{"date": "2026-12-24", "time": "19:30", "partySize": 3, "guestName": "Yaa Boateng", "phone": "0209988776"}
```

The response is the existing reservation representation, and `Location` is the existing
`/api/reservations/{id}`.

| Status | When | What the client should do |
| --- | --- | --- |
| `201` | Reserved, or a replay of an earlier success | Show the confirmation |
| `400` | Missing or invalid key or field, malformed JSON, party larger than the table, time in the past | Correct the request |
| `404` | The table does not exist | Choose another table |
| `409` | The table is taken for an overlapping seating | Choose another table or time |
| `422` | The key was already used for a different reservation | Fix the client: new booking, new key |

Errors keep the API's current shape (`timestamp`, `status`, `error`, `message`, `fields`).
On a `400`, `fields` names each invalid input.

## When the same request arrives twice

The client creates one `Idempotency-Key` per booking and sends it on every retry. The
server stores the key with the request and the original response.

| What arrives | Result |
| --- | --- |
| Same key, same details | The original `201`, body and `Location`, plus `Idempotency-Replayed: true` |
| Same key, different details | `422` |
| Different key, same table and overlapping time | `409` |
| Same key, after an earlier error | Evaluated afresh: nothing was created, and the slot may now be free |
| Same key, after the booking was changed or cancelled | The original `201`; a late retry never revives a cancelled booking |
| Two copies at the same moment | One creates the booking, the other gets the replay |

Only a `201` without the replay header creates anything. The service checks the key first,
so a retry does not conflict with its own booking. It then checks for conflicts and saves,
all as one atomic operation.

**Why a required key?** A `409` alone would stop the duplicate, but tell a diner whose
booking succeeded that the table is taken. Matching on details cannot tell a retry from
a deliberate rebooking. An optional key would fail silently when forgotten.

## Decisions to review

1. **The old `POST /api/reservations` is unchanged**, so it can still double-book until the
   app moves over. The new route sees its bookings and will not book over them.
2. **Overlapping seatings conflict.** A seating lasts 2 hours by default (configurable):
   19:00 blocks 20:30, not 21:00. The brief does not define a slot; the owner should confirm.
3. **Storage stays in memory**, as in the starter. Data and keys are lost on restart, and the
   guarantees cover one running instance. Production needs a database and its constraints.
4. **History contains names and phone numbers**, and the API has no authentication. Restrict
   this route to staff before exposing it publicly.

**Waitlist:** a separate resource and service that calls the same reserve operation when a
table frees up. This contract does not change.
