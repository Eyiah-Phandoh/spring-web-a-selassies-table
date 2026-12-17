# Selassie's Table: Reservations API

The API behind Selassie's Table's booking app: tables, availability and reservations. It can
take a reservation safely over an unreliable connection: a retry through the new reserve route
never books twice.

Built with Spring Boot 4.1 on Java 21, in controller, service and repository layers. Data is
kept in memory, so it is lost on restart.

## Documents

| Document | What it covers |
| --- | --- |
| [API design note](docs/api-design.md) | Resources, status codes, and what happens when a request arrives twice |
| [Design rationale](docs/design-rationale.md) | Why it works this way, the coming waitlist, the improvement, and known limits |
| [Test note](docs/test-note.md) | What the tests cover and what they do not |
| [OpenAPI spec](docs/openapi.yaml) | The exact contract, for people and tools |

## Running it

Needs JDK 21 and Maven.

```bash
mvn spring-boot:run      # starts the API on http://localhost:8080
mvn test                 # runs all the tests
```

The interactive API page is at `http://localhost:8080/swagger-ui.html`.

## The endpoints

| Method | Path | What it does |
| --- | --- | --- |
| **POST** | **`/api/tables/{tableId}/reservations`** | **Reserve a table, safe to retry** |
| **GET** | **`/api/availability?date=&time=&partySize=`** | **List free tables that fit a party** |
| **GET** | **`/api/reservations/{id}/history`** | **List every change to a reservation, even once cancelled** |
| GET | `/api/tables` | List the tables |
| GET | `/api/tables/{id}` | Fetch one table |
| POST | `/api/tables` | Add a table |
| PUT | `/api/tables/{id}` | Change a table |
| DELETE | `/api/tables/{id}` | Remove a table |
| GET | `/api/reservations` | List reservations (optional `?date=YYYY-MM-DD`) |
| GET | `/api/reservations/{id}` | Fetch one reservation |
| POST | `/api/reservations` | Make a reservation, without retry protection |
| PUT | `/api/reservations/{id}` | Change a reservation |
| DELETE | `/api/reservations/{id}` | Cancel a reservation |

Routes in bold are new. The others work as before, which means that the old `POST` and `PUT`
can still double-book. Switch on `reservations.refuse-clashes-on-old-routes` to make them return
`409` instead. The [migration plan](docs/design-rationale.md#migration-plan) says when.

## Reserving a table

See what is free:

```bash
curl "http://localhost:8080/api/availability?date=2027-01-15&time=19:30&partySize=3"
```

```json
[{"id":2,"label":"T2","seats":4,"area":"Main floor"},{"id":3,"label":"T3","seats":4,"area":"Main floor"},{"id":4,"label":"T4","seats":6,"area":"Terrace"}]
```

Reserve one. Use a new key for each booking, and the same key for every retry of it:

```bash
curl -i -X POST http://localhost:8080/api/tables/3/reservations \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: example-booking-1" \
  -d '{"date":"2027-01-15","time":"19:30","partySize":3,"guestName":"Yaa Boateng","phone":"0209988776"}'
```

```http
HTTP/1.1 201
Location: http://localhost:8080/api/reservations/3

{"id":3,"tableId":3,"date":"2027-01-15","time":"19:30:00","partySize":3,"guestName":"Yaa Boateng","phone":"0209988776"}
```

The body may repeat `tableId`, but it must match the path.

Run the same command again, as an app would after a timeout. The response is the same, with
one extra header, and there is still only one reservation:

```http
HTTP/1.1 201
Location: http://localhost:8080/api/reservations/3
Idempotency-Replayed: true
```

Run it with another key and the table is taken:

```http
HTTP/1.1 409

{"timestamp":"...","status":409,"error":"Conflict","code":"TABLE_TAKEN","message":"Table 3 is already taken at 19:30 on 2027-01-15","fields":{}}
```

## Errors

| Status | Code | Meaning |
| --- | --- | --- |
| `400` | | An input is missing or invalid, or the time is in the past |
| `404` | | The table or reservation does not exist |
| `409` | `TABLE_TAKEN` | The table is taken for an overlapping seating |
| `409` | `BOOKING_CANCELLED` | A retry of a reservation that has since been cancelled. Use a new key to book again. |
| `422` | `PARTY_TOO_LARGE` | The party is larger than the table |
| `422` | `KEY_REUSED` | The key was already used for a different request |

Decide what to do from `code`, because two errors share each of those statuses. On a `400` or
`422` from the new routes, `fields` names each input at fault:

```json
{"timestamp":"...","status":422,"error":"Unprocessable Content","code":"PARTY_TOO_LARGE","message":"partySize must be at most 2 for this table","fields":{"partySize":"must be at most 2 for this table"}}
```

The older routes return a shorter body, without `message` and `fields`, when the JSON or an id
cannot be read. The OpenAPI spec describes both.

## Settings

In `src/main/resources/application.properties`:

| Setting | Default | What it does |
| --- | --- | --- |
| `reservations.seating-length` | `2h` | How long a reservation holds its table |
| `reservations.time-zone` | `Africa/Accra` | Decides whether a time is in the past |
| `reservations.key-lifetime` | `24h` | How long a retry is recognised |
| `reservations.key-cleanup-interval` | `1h` | How often expired keys are deleted |
| `reservations.refuse-clashes-on-old-routes` | `false` | Whether the old `POST` and `PUT` refuse a taken table with `409`, or double-book and log a warning |

## After changing the API

A test fails if `docs/openapi.yaml` no longer matches the app. Export it again while the app
is running:

```bash
curl -o docs/openapi.yaml http://localhost:8080/v3/api-docs.yaml
```
