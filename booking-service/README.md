# booking-service (TripSaga)

The **Saga orchestrator**. One `POST /bookings` reserves a flight seat, reserves a hotel room and
takes the payment. If a later step fails, it **undoes the earlier steps in reverse order**
(compensation). It owns `booking_db` only; it talks to flight-, hotel- and payment-service over REST
(OpenFeign) and never touches their databases.

## What you need

- JDK 17 or newer, Maven 3.9+
- MySQL 8 (not needed for the tests or the `h2` profile)
- discovery-server (8761), then flight-service (8081), hotel-service (8082) and payment-service (8083) running, for real bookings

## Setup and run

Uses the same root `.env` as the other services (`DB_USERNAME`, `DB_PASSWORD`; template:
`.env.example`). `booking_db` is created on first start. Start it from the `booking-service` folder
(the `.env` path is relative to the working directory), or with the **Booking Service** VS Code
launch configuration.

```powershell
cd booking-service
mvn spring-boot:run                                   # MySQL
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"   # in-memory, no MySQL
```

It listens on **http://localhost:8084**.

### Configuration (all overridable by environment variable)

The other services are found **by name through Eureka** (discovery-server on 8761, address from
`EUREKA_URL`, default `http://localhost:8761/eureka/`). Setting a `*_SERVICE_URL` bypasses Eureka for
that service.

| Property | Env variable | Default |
|---|---|---|
| `tripsaga.services.flight-url` | `FLIGHT_SERVICE_URL` | empty = look up `flight-service` in Eureka |
| `tripsaga.services.hotel-url` | `HOTEL_SERVICE_URL` | empty = look up `hotel-service` in Eureka |
| `tripsaga.services.payment-url` | `PAYMENT_SERVICE_URL` | empty = look up `payment-service` in Eureka |
| `spring.cloud.openfeign.client.config.default.connect-timeout` | | 2000 ms |
| `spring.cloud.openfeign.client.config.default.read-timeout` | | 5000 ms |
| `tripsaga.compensation.max-attempts` | | 3 |
| `tripsaga.compensation.retry-delay-ms` | | 500 |

## Login and roles

Two accounts are seeded at startup from `.env` (names in `.env.example`): `SEED_USER_USERNAME` /
`SEED_USER_PASSWORD` (role USER) and `SEED_ADMIN_USERNAME` / `SEED_ADMIN_PASSWORD` (role ADMIN).
An account whose password is not set is not created (a warning is logged). Passwords are stored as
BCrypt hashes. `POST /auth/register` (public) creates more USER accounts: 201 with the same body as login, 400 for an invalid username or password, 409 for a taken username (case ignored). Nobody can register as ADMIN. There is no password reset.

`POST /auth/login` `{ "username": "...", "password": "..." }` returns
`{ token, expiresAt, username, role }`. Send the token as `Authorization: Bearer <token>` on every
other call. `GET /auth/me` returns the caller.

The token is a JWT signed with HS256 using `JWT_SECRET` from the root `.env` (at least 32 bytes;
startup fails without it). Claims: `iss=tripsaga`, `sub` = user id, `username`, `role`, `iat`,
`exp` (`AUTH_TOKEN_TTL`, default `1h`) and a random `jti`. Signing and verification use Spring
Security's Nimbus JOSE support. The api-gateway verifies the same token with the same secret;
booking-service verifies it again and never reads identity headers.

**Logout with stateless tokens.** Nothing about a token is stored on the server, so nothing can be
revoked. `POST /auth/logout` returns 204 and the frontend deletes its copy of the token, but a copy
someone kept stays valid until its `exp`. That is why tokens are short-lived (1 hour by default).
A role change or a password change also takes effect only at the next login. Revoking at once would
need a server-side denylist of `jti` values that the gateway checks, which is not built.

No/invalid/expired token = **401**. A USER on any `/admin/**` endpoint = **403**.

| Endpoint | Who | What |
|---|---|---|
| `POST /bookings`, `GET /bookings`, `GET /bookings/{id}` | any logged-in user | own bookings only; someone else's id is 404 |
| `GET /admin/bookings`, `GET /admin/bookings/{id}` | ADMIN | every booking, full step log, failure type |
| `GET /admin/failure-rules` | ADMIN | all rules |
| `PUT /admin/failure-rules` `{type, targetId?, enabled}` | ADMIN | switch one rule on/off (created the first time) |
| `DELETE /admin/failure-rules` | ADMIN | reset all: removes every rule |

### Admin failure rules (replace `simulateFailureAt`)

| `type` | `targetId` | Effect |
|---|---|---|
| `FLIGHT` | flight id | the flight step fails for that flight; flight-service is **not called** |
| `HOTEL` | hotel id | the hotel step fails for that hotel; hotel-service is not called |
| `PAYMENT_DECLINE` | none | every payment is declined; payment-service is not called |
| `AFTER_PAYMENT` | none | all three steps succeed for real, then confirmation fails (refund + releases) |

A booking reads the enabled rules once when it starts. If several apply, the **first saga step that
matches** fails. The step log marks that step `SIMULATED`; real failures stay `BUSINESS` or
`TECHNICAL`. Only the admin view shows `failureType` and the rule; a user sees an ordinary failure
message and no `failureType` at all.

## Bookings

`POST /bookings`

```json
{ "flightId": 1, "hotelId": 1, "cardNumber": "4111 1111 1111 1111" }
```

There is no amount in the request: **total = flight `price` + one hotel `pricePerNight`**, looked
up from the other services. The owner is taken from the token. Sending `simulateFailureAt` is now a 400.

| Situation | HTTP | Booking created? |
|---|---|---|
| Booking created, ended `CONFIRMED` or `FAILED` | **201**, booking in body | yes |
| Missing/invalid field, card not 12-19 digits, malformed JSON | 400 `{status, message}` | no |
| Flight or hotel id unknown | 404 `{status, message}` | no |
| flight- or hotel-service unreachable / 5xx during the price lookup | 503 `{status, message}` | no |

`GET /bookings` (the caller's own, newest first) and `GET /bookings/{id}` (404 if unknown or not yours).

Example response (admin view, `GET /admin/bookings/4`, with the rule "fail hotel 1" on):

```json
{ "id": 4, "ownerUsername": "...", "flightId": 1, "hotelId": 1, "totalAmount": 8000.00, "cardLastFour": "1111",
  "status": "FAILED", "sagaStep": "COMPENSATED",
  "flightReservationId": 7, "hotelReservationId": null, "paymentId": null,
  "failureType": "SIMULATED",
  "failureReason": "Simulated failure at hotel reservation, hotel-service was not called (admin rule: fail hotel 1)",
  "compensationComplete": true,
  "compensationLog": "release flight reservation 7: OK",
  "steps": [
    { "step": "FLIGHT",  "action": "EXECUTE",    "outcome": "SUCCESS", "failureType": null,        "message": "Seat reserved (reservation 7)", "timestamp": "..." },
    { "step": "HOTEL",   "action": "EXECUTE",    "outcome": "FAILED",  "failureType": "SIMULATED", "message": "Simulated failure at hotel reservation ...", "timestamp": "..." },
    { "step": "PAYMENT", "action": "EXECUTE",    "outcome": "SKIPPED", "failureType": null,        "message": "Not run: hotel reservation failed", "timestamp": "..." },
    { "step": "CONFIRM", "action": "EXECUTE",    "outcome": "SKIPPED", "failureType": null,        "message": "Not run: hotel reservation failed", "timestamp": "..." },
    { "step": "HOTEL",   "action": "COMPENSATE", "outcome": "SKIPPED", "failureType": null,        "message": "No room was reserved: nothing to release", "timestamp": "..." },
    { "step": "FLIGHT",  "action": "COMPENSATE", "outcome": "SUCCESS", "failureType": null,        "message": "Release flight reservation 7", "timestamp": "..." }
  ],
  "createdAt": "...", "updatedAt": "..." }
```

The owner's own view (`GET /bookings/4`) of the same booking has no `failureType` anywhere, and the
hotel step and `failureReason` read `Hotel reservation failed: the room could not be reserved`.

### Step log

`steps` is the ordered record of the saga, stored in table `booking_step` (one row per entry,
ordered by `seq`). Steps are `FLIGHT`, `HOTEL`, `PAYMENT`, `CONFIRM`; `action` is `EXECUTE` or
`COMPENSATE`; `outcome` is `SUCCESS`, `FAILED` or `SKIPPED`.

- A failed forward step carries `failureType`: `SIMULATED` for an admin failure rule (admin view only), `BUSINESS` (sold
  out, payment declined) or `TECHNICAL` (timeout, 5xx, unexpected error) for a real failure. The
  message is the real reason, e.g. `Hotel reservation failed (business): HTTP 409 - No rooms available...`.
- Forward steps after the failed one are logged `SKIPPED`.
- Compensation is logged in the order it ran (reverse): `SUCCESS` or `FAILED` for a real
  refund/release, `SKIPPED` for the failed step itself when it left nothing to undo (e.g. a
  declined payment: nothing to refund).
- `compensationLog` (the older one-line text) is still filled in.
- Bookings created before this change have an empty `steps` list.

## The Saga

```
save PENDING -> reserve flight -> reserve hotel -> pay -> CONFIRMED
                     |                |             |
                  on failure: refund (if paid) -> release hotel -> release flight -> FAILED
```

| Fails at | Undone (in this order) | failureType |
|---|---|---|
| Flight reserve (409 sold out) | nothing | BUSINESS |
| Hotel reserve (409 sold out) | release flight | BUSINESS |
| Payment `status: FAILED` (e.g. card ends in `0000`) | release hotel, release flight | BUSINESS |
| Any step: timeout, connection refused, HTTP 5xx | whatever was done before it | TECHNICAL |
| Admin rule `FLIGHT` (flight-service not called) | nothing | SIMULATED |
| Admin rule `HOTEL` (hotel-service not called) | release flight | SIMULATED |
| Admin rule `PAYMENT_DECLINE` (payment-service not called) | release hotel, release flight | SIMULATED |
| Admin rule `AFTER_PAYMENT` (before confirming) | refund, release hotel, release flight | SIMULATED |

Design decisions:

- **Statuses** are only `PENDING`, `CONFIRMED`, `FAILED`. The finer progress is in `sagaStep`
  (`STARTED, FLIGHT_RESERVED, HOTEL_RESERVED, PAYMENT_COMPLETED, COMPLETED, COMPENSATING,
  COMPENSATED, COMPENSATION_FAILED`).
- **No transaction across remote calls.** The orchestrator has no `@Transactional`; each
  `save()` commits on its own, right after each step, so every reservation/payment ID is stored as
  soon as it is known.
- **Payment success is read from the body**: HTTP 200 with `status: FAILED` is a decline.
- **Business vs technical**: 409 or payment `FAILED` = BUSINESS; no response, 5xx or other
  unexpected errors = TECHNICAL. The failure reason says which step failed and why.
- **No retry of reserve or pay** (not idempotent: a retry could reserve twice or charge twice).
  Feign's retryer is explicitly `NEVER_RETRY`.
- **Release and refund are retried** up to 3 attempts in total (they are idempotent on the other side),
  but only for transient errors (no response, 5xx); a 4xx will not change on retry.
- **A failed compensation does not stop the others.** The booking ends `FAILED` with
  `compensationComplete: false`, `sagaStep: COMPENSATION_FAILED`, a `compensationLog`, and an
  `ERROR` log line with all IDs for manual follow-up.
- **The card number** is used in memory only, passed to payment-service, and never stored or
  logged. The booking keeps the last four digits; request objects mask the card in `toString()`.

## Known limitations (documented, not fixed)

- **Lost response**: if a reserve or pay call succeeds on the other side but the response is lost
  (e.g. read timeout), booking-service has no reservation/payment ID and cannot undo it. That seat,
  room or payment stays taken. A fix would need idempotency keys or a lookup by `bookingId`.
- **Crash recovery**: if booking-service stops mid-saga, the booking stays `PENDING` and nothing
  resumes or compensates it automatically.
- Compensation retries are synchronous and immediate (short fixed pause); there is no background
  retry queue.

## Tests

```powershell
cd booking-service
mvn test
```

22 tests start the real application on in-memory H2 with the three Feign clients mocked (no MySQL,
no other services, no `.env`). They cover: success (server-side total, call order, no compensation,
card never in response or logs); flight sold out; hotel sold out; payment declined with HTTP 200;
failure after payment (refund -> hotel -> flight order); payment timeout (technical, not retried);
hotel 5xx; a compensation call failing 3 times while the others still run; a compensation succeeding
on retry; a 4xx compensation not retried; each simulated failure point `FLIGHT`, `HOTEL`, `PAYMENT`
(the service for that step is never called; compensation order checked); an unknown failure point
(400); the step log in the JSON response; validation (400); unknown flight/hotel (404); lookup
service down (503); and the GET endpoints. Each scenario checks the final stored booking and its
exact step log, so real failures (`BUSINESS`, `TECHNICAL`) are checked to be logged differently
from `SIMULATED` ones.

## Try it by hand (PowerShell)

```powershell
$h = @{ "Content-Type" = "application/json" }
Invoke-RestMethod -Method Post -Uri http://localhost:8084/bookings -Headers $h -Body '{"flightId":1,"hotelId":1,"cardNumber":"4111111111111111"}'
Invoke-RestMethod -Method Post -Uri http://localhost:8084/bookings -Headers $h -Body '{"flightId":1,"hotelId":1,"cardNumber":"4111111111110000"}'
Invoke-RestMethod -Method Post -Uri http://localhost:8084/bookings -Headers $h -Body '{"flightId":1,"hotelId":1,"cardNumber":"4111111111111111","simulateFailureAt":"AFTER_PAYMENT"}'
Invoke-RestMethod -Method Post -Uri http://localhost:8084/bookings -Headers $h -Body '{"flightId":1,"hotelId":1,"cardNumber":"4111111111111111","simulateFailureAt":"HOTEL"}'
Invoke-RestMethod http://localhost:8084/bookings
Invoke-RestMethod http://localhost:8081/flights/1   # availableSeats back where it was after a FAILED booking
```
