# Test note

Run everything with `mvn test`. There are 176 tests, including the 13 that came with the
starter, which are unchanged.

## What is covered

| Test class | What it shows |
| --- | --- |
| `ReservationApiTest`, `TableApiTest` | The starter's tests still pass, unedited |
| `LegacyContractTest` | Existing response fields, error bodies and looser rules have not moved |
| `ReserveTableApiTest` | The reserve route: `201`, replay, and each `400`, `404`, `409` and `422` with its code |
| `ReserveTableServiceTest` | Every retry rule, including a change, a cancellation, expiry and a failed save |
| `ReserveTableRetryHttpTest` | The same request sent twice at once over real HTTP makes one booking |
| `ReservationConflictTest`, `ReservationConflictApiTest` | Overlaps, midnight, and old and new routes refusing a table taken through the other |
| `LocationHeaderTest` | Every create route builds its link the same way, with and without a trusted proxy |
| `ErrorLoggingTest` | Refusals and failures are logged without guest details or keys, and a failure's response is unchanged |
| `RepositorySafeguardsTest` | The repositories refuse to revive a cancelled booking or replace an active key, without relying on the lock |
| `ReservationHistoryApiTest` | A changed and cancelled booking can be reconstructed |
| `AvailabilityApiTest` | The list agrees with what can actually be reserved |
| `IdempotencyKeyCleanupTest` | Cleanup deletes only expired keys, and is scheduled every hour |
| `OpenApiContractTest` | `docs/openapi.yaml` matches the running app |

## Proof that a retry makes no duplicate

- **One after the other:** the second response is the first one again, marked as a replay, and
  there is still one reservation.
- **At the same moment:** two threads send the same key. One books and the other gets the
  replay, over 200 rounds in the service and 5 over HTTP.
- **Different keys, same slot, same moment:** one booking and one clash, over 200 rounds.
- **An old `PUT` and a new `POST`, same slot, same moment:** one winner, over 200 rounds.

These tests could pass by luck, so the lock was removed in a scratch copy as a check. The
service-level ones failed in every one of three runs. That check was manual and is not part of
the suite.

## What is not covered

- **Restarts and several running instances.** Storage and the lock are in memory, so neither
  is protected. This is a limit of the design, not only of the tests.
- **Load.** The simultaneous tests use two to eight threads. Each check scans all bookings,
  which has not been measured with many of them.
- **Removing a table while it is being reserved.** The two do not share a lock, so a
  reservation could be made on a table that has just been removed.
- **A lost reply on the network.** Tests send the request again; they do not cut the connection
  part-way through.
- **Security.** There is no login to test, and history is open to anyone who can reach it.
- **Error bodies in the spec.** Ten chosen cases are checked against the expected shape. The
  rest rely on the file comparison, which shows that the file is current, not that it is right.
- **Daylight saving.** Accra has none. A time zone that does could make a seating look an hour
  longer or shorter on two nights a year.

## If tests fail to start on Windows

`Unable to establish loopback connection` comes from Java, not from this project. Point Java's
socket files at another folder:

```bash
mvn test "-DargLine=-Djdk.net.unixdomain.tmpdir=C:/nonexistent"
```
