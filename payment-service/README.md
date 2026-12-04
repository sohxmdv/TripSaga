# payment-service (TripSaga)

A **mock** payment service: no real payment gateway, no real money. It decides whether a payment
succeeds or is declined by a fixed, repeatable rule, and records the attempt. A successful payment can later be refunded, which is the compensation
step of the booking saga. It knows nothing about flights, hotels or bookings: booking-service will
call it over REST.

## What you need

- JDK 17 or newer
- Maven 3.9+ (or an IDE that brings its own)
- MySQL 8 running locally (not needed for the tests or the `h2` profile)

## One-time setup: the root `.env` file

Database credentials are never stored in this project's source. They live in a `.env` file in the
**repository root** (the folder that contains `flight-service`, `hotel-service` and
`payment-service`), which Git ignores. If you already created it for the other services, there is
nothing more to do.

1. In the repository root, copy the template (only if you do not have a `.env` yet):

```powershell
Copy-Item .env.example .env
```

2. Open `.env` and use your own MySQL login:

```
DB_USERNAME=your_mysql_username
DB_PASSWORD=your_mysql_password
```

Rules for `.env`: one `KEY=value` per line, no quotes, no `export`, no `#` after a value, and no
backslash in the password. Save it as UTF-8. The file must be named exactly `.env`, not `.env.txt`.

The database `payment_db` is created automatically on first start.

## How `.env` is loaded

`application.properties` contains one line:

```
spring.config.import=optional:file:../.env[.properties]
```

The path is relative to the **working directory**, so the service must be started with
`payment-service` as its working directory: `mvn spring-boot:run` from the `payment-service`
folder, or a VS Code launch configuration whose `cwd` is `${workspaceFolder}/payment-service`.
A real operating-system environment variable named `DB_USERNAME` or `DB_PASSWORD` overrides the
`.env` value.

## Run it

```powershell
cd payment-service
mvn spring-boot:run
```

It listens on **http://localhost:8083**. There is no seed data: the table fills as payments are made.

## Run without MySQL (in-memory H2)

```powershell
cd payment-service
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
```

No `.env` and no MySQL are needed. Data disappears when the app stops.

## Run the automated tests

```powershell
cd payment-service
mvn test
```

The 26 tests (18 for payments, 8 for refunds) start the real application on in-memory H2 and need
neither `.env` nor MySQL. The refund tests cover: a successful refund, a duplicate refund (same
refund returned, no second refund), 8 simultaneous refund requests (exactly one refund is made), an
unknown payment id, a non-numeric payment id, refunding a declined payment, refunding an
invalid-card payment, and refunding one payment leaving other payments alone.

## The endpoint

`POST /payments`

Request body:

```json
{ "bookingId": 101, "amount": 8000.00, "cardNumber": "4111 1111 1111 1111" }
```

Response (HTTP **200**, whether the payment succeeded or was declined):

```json
{ "paymentId": 1, "status": "SUCCESS", "failureReason": null }
```

```json
{ "paymentId": 2, "status": "FAILED", "failureReason": "Card declined" }
```

| Situation | HTTP | Body |
|---|---|---|
| Card accepted | 200 | `status: "SUCCESS"`, `failureReason: null` |
| Card number ends in `0000` | 200 | `status: "FAILED"`, `failureReason: "Card declined"` |
| Card number is not 12 to 19 digits (spaces and hyphens are ignored) | 200 | `status: "FAILED"`, `failureReason: "Invalid card number"` |
| `bookingId`, `amount` or `cardNumber` missing, or `amount` is zero, negative, rounds to zero or above 99999999.99 | 400 | `{"status":400,"message":"..."}` |
| Body is not valid JSON | 400 | Spring's default error body |

**Why a decline is HTTP 200:** a declined card is a normal answer, not a failure of the service.
booking-service can then tell "the payment was refused" (show the reason, undo the reservations)
apart from "the payment service did not answer properly" (timeout, 5xx). Both lead to compensation,
but the result screen shows a different reason.

## Refunds (compensation)

`POST /payments/{paymentId}/refunds` (no request body)

Gives the **full amount** of a **successful** payment back. booking-service calls it as the
compensation step when something fails after the payment has already succeeded.

| Situation | HTTP | Body |
|---|---|---|
| First refund of a successful payment | **201** | `{"refundId":1,"paymentId":5,"status":"COMPLETED","amount":8000.00}` |
| The same payment refunded again (a repeat or a simultaneous request) | **200** | the same body, with the same `refundId`; no second refund is made |
| `paymentId` does not exist | 404 | `{"status":404,"message":"Payment 99 not found"}` |
| The payment failed (declined card or invalid card) | 409 | `{"status":409,"message":"Payment 7 failed, so there is nothing to refund"}` |
| `paymentId` is not a number | 400 | Spring's default error body |

Both 201 and 200 mean "this payment is refunded", so a caller that retries after a timeout can
treat any 2xx as success.

**Statuses**

| Where | Value | Meaning |
|---|---|---|
| payment | `SUCCESS` | the charge went through |
| payment | `FAILED` | the charge was declined; it can never be refunded |
| payment | `REFUNDED` | a successful payment that has been refunded (stored on the row; `POST /payments` itself only answers `SUCCESS` or `FAILED`) |
| refund | `COMPLETED` | the mock refund went through (a refund row exists only once a refund has happened) |

**How a payment can only be refunded once.** The payment changes from `SUCCESS` to `REFUNDED` in
one conditional SQL statement, and only the request that makes that change creates the refund
record. Any repeated or simultaneous request finds the payment already `REFUNDED` and gets the
existing refund back. As a last safeguard, `refund.payment_id` is unique in the database.

## Try it by hand

Windows PowerShell:

```powershell
# succeeds
Invoke-RestMethod -Method Post -Uri http://localhost:8083/payments -ContentType "application/json" -Body '{"bookingId":101,"amount":8000.00,"cardNumber":"4111111111111111"}'
# declined (ends in 0000), still HTTP 200
Invoke-RestMethod -Method Post -Uri http://localhost:8083/payments -ContentType "application/json" -Body '{"bookingId":102,"amount":8000.00,"cardNumber":"4111111111110000"}'
# refund the successful payment (use the paymentId you got back): first call 201
Invoke-RestMethod -Method Post -Uri http://localhost:8083/payments/1/refunds
# the same call again: 200, same refundId, no second refund
Invoke-RestMethod -Method Post -Uri http://localhost:8083/payments/1/refunds
# refunding the declined payment (use its paymentId) fails with 409
Invoke-RestMethod -Method Post -Uri http://localhost:8083/payments/2/refunds
```

macOS / Linux / Git Bash:

```bash
curl -X POST localhost:8083/payments -H "Content-Type: application/json" -d '{"bookingId":101,"amount":8000.00,"cardNumber":"4111111111111111"}'
curl -X POST localhost:8083/payments/1/refunds      # 201 the first time, 200 (same refund) after that
```

In Postman: POST with a raw JSON body. To see the stored rows: `SELECT * FROM payment_db.payment;` and `SELECT * FROM payment_db.refund;`

## Card numbers

For the demo: **any card number ending in `0000` is declined**, anything else (12 to 19 digits)
succeeds. The full card number is used only in memory to make the decision. It is **not stored**:
the table keeps only the last four digits, and the request's `toString()` masks the number so it
cannot end up in a log line.

## Scope notes

- Refunds are always for the full amount. There are no partial refunds.
- There is no duplicate-charge protection yet: the same `bookingId` posted twice creates two payment
  rows. A strategy based on `bookingId` has been proposed and is waiting for review.

## Troubleshooting

- `Access denied for user '${DB_USERNAME}'@'localhost'` (the text `${DB_USERNAME}` appears literally):
  the `.env` file was not found, so the placeholder was never replaced. Check that `.env` is in the
  repository root, is named exactly `.env`, and that the service was started from the
  `payment-service` folder.
- `Access denied for user 'your_name'@'localhost'` (a real name): the password in `.env` is wrong.
- `Data truncated for column 'status'` (or similar) when refunding on MySQL: `payment_db` was created
  by the earlier version of this service, whose `status` column does not know the new `REFUNDED`
  value, and `ddl-auto=update` does not change existing columns. `payment_db` only holds test
  payments, so the fix is to run `DROP DATABASE payment_db;` in MySQL and start the service again.
- `Communications link failure`: MySQL is not running, or not on port 3306.
- `Port 8083 was already in use`: another copy is running. Stop it, or change `server.port`.

## Idempotency and the read APIs (v3)

- `POST /payments` charges a booking successfully at most once. This is enforced by the unique column `payment.charged_booking_id`, which is set only on SUCCESS.
  - A repeat, or a request that loses a race, gets the original payment back with `"replayed": true`.
  - A different amount or method gets 409.
  - FAILED attempts do not count.
  - A refunded booking returns its REFUNDED payment and is not charged again.
- The response is `{paymentId, reference, status, failureReason, replayed}`.
- `GET /me/payments`, `GET /me/payments/{id}` (404 if the payment isn't yours) and `GET /me/wallet` need a valid JWT. The user comes from the token, never from a parameter or header.
- `GET /admin/payments` takes the filters `status`, `method`, `user`, `bookingId`, `from` and `to` (dates), and needs an ADMIN token. It returns `{totals, payments (latest 200), truncated}`. `GET /admin/payments/{id}` returns the receipt.
- `JWT_SECRET` must match booking-service (the root `.env`).
