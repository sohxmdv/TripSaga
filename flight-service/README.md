# flight-service (TripSaga)

Owns flights, seat inventory and flight reservations. It knows nothing about hotels, payments or
bookings: booking-service will call it over REST.

## What you need

- JDK 17 or newer
- Maven 3.9+ (or an IDE that brings its own)
- MySQL 8 running locally (not needed for the tests or the `h2` profile)

## One-time setup: the root `.env` file

Database credentials are never stored in this project's source. They live in a `.env` file in the
**repository root** (the folder that contains `flight-service` and `hotel-service`), which Git ignores.

1. In the repository root, copy the template:

```powershell
Copy-Item .env.example .env
```

2. Open `.env` and replace the placeholders with your own MySQL login:

```
DB_USERNAME=your_mysql_username
DB_PASSWORD=your_mysql_password
```

Rules for `.env`: one `KEY=value` per line, no quotes, no `export`, no `#` after a value, and no
backslash in the password. Save it as UTF-8 (VS Code does this by default; avoid `echo > .env` in
Windows PowerShell 5.1, which writes UTF-16). The file must be named exactly `.env`, not `.env.txt`.

The database `flight_db` is created automatically on first start.

## How `.env` is loaded

`application.properties` contains one line:

```
spring.config.import=optional:file:../.env[.properties]
```

Spring Boot reads that file as properties, and the datasource settings refer to `DB_USERNAME` and
`DB_PASSWORD`. The path is relative to the **working directory**, so the service must be started
with `flight-service` as its working directory:

- `mvn spring-boot:run` run from the `flight-service` folder: the plugin uses the module folder as the working directory.
- VS Code: the **Flight Service** launch configuration sets `cwd` to `${workspaceFolder}/flight-service`.

A real operating-system environment variable named `DB_USERNAME` or `DB_PASSWORD` overrides the
`.env` value. If `.env` is missing, the import is skipped silently (see Troubleshooting).

## Run it

```powershell
cd flight-service
mvn spring-boot:run
```

It listens on **http://localhost:8081**. On first start it creates the tables and inserts three
demo flights (Bengaluru to Goa) with 3, 2 and 1 seats, so "sold out" is quick to show.

In VS Code you can instead use Run and Debug and pick **Flight Service**.

## Run without MySQL (in-memory H2)

```powershell
cd flight-service
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
```

No `.env` and no MySQL are needed. Data disappears when the app stops.

## Run the automated tests

```powershell
cd flight-service
mvn test
```

The 12 tests start the real application on in-memory H2 and need neither `.env` nor MySQL. They
check: listing flights, reserve takes a seat, sold-out gives 409, unknown flight gives 404, missing
bookingId gives 400, release gives the seat back, releasing twice gives back only one seat, a
released seat can be reserved again, and many simultaneous reservations never oversell.

## Endpoints

| Method and path | Purpose | Success | Failure |
|---|---|---|---|
| `GET /flights` | List flights | 200 | |
| `GET /flights/{id}` | One flight | 200 | 404 |
| `POST /flights/{id}/reservations` body `{"bookingId": 101}` | Reserve one seat | 201 `{reservationId, status: "RESERVED"}` | 409 no seats, 404 unknown flight, 400 missing bookingId |
| `POST /flight-reservations/{reservationId}/release` | Compensation: give the seat back | 200 `{reservationId, status: "RELEASED"}` (also when already released) | 404 unknown reservation |

Errors come back as `{"status": 409, "message": "No seats available on flight 3"}`.

## Try it by hand

Windows PowerShell:

```powershell
Invoke-RestMethod http://localhost:8081/flights
Invoke-RestMethod -Method Post -Uri http://localhost:8081/flights/1/reservations -ContentType "application/json" -Body '{"bookingId":101}'
Invoke-RestMethod http://localhost:8081/flights/1                                   # availableSeats is now 2
Invoke-RestMethod -Method Post -Uri http://localhost:8081/flight-reservations/1/release   # back to 3
Invoke-RestMethod -Method Post -Uri http://localhost:8081/flight-reservations/1/release   # again: still 3, not 4
```

macOS / Linux / Git Bash:

```bash
curl localhost:8081/flights
curl -X POST localhost:8081/flights/1/reservations -H "Content-Type: application/json" -d '{"bookingId":101}'
curl -X POST localhost:8081/flight-reservations/1/release
```

Sold-out check (flight 3 has one seat): reserve it twice. The first returns 201, the second 409.
Postman works too: POST with a raw JSON body.

## The two safeguards

- **Atomic reserve:** "is a seat free?" and "take it" are one SQL statement
  (`UPDATE ... SET available_seats = available_seats - 1 WHERE id = ? AND available_seats > 0`).
  If it changes 0 rows the flight is sold out, and two simultaneous bookings cannot both take the last seat.
- **Idempotent release:** a reservation changes from `RESERVED` to `RELEASED` only once, and the seat
  counter goes up only when that change really happened, so a repeated release cannot inflate the inventory.

## Troubleshooting

- `Access denied for user '${DB_USERNAME}'@'localhost'` (the text `${DB_USERNAME}` appears literally):
  the `.env` file was not found, so the placeholder was never replaced. Check that `.env` is in the
  repository root, is named exactly `.env`, and that the service was started from the `flight-service`
  folder (or through the VS Code launch configuration).
- `Access denied for user 'your_name'@'localhost'` (a real name): the password in `.env` is wrong.
- `Communications link failure`: MySQL is not running, or not on port 3306.
- `Port 8081 was already in use`: another copy is running. Stop it, or change `server.port`.

## Search, availability and admin management

- `GET /flights?origin=&destination=` filters by route (case-insensitive exact match). The list includes inactive
  flights with `"active": false`, so old bookings can still show them; the frontend marks them "Not available".
- **Seeding** is keyed by flight number: 8 demo flights, and an existing database receives only the
  missing ones. Restarting never duplicates anything.
- **Reserving** an inactive or full flight is refused (409) by the reserve UPDATE itself
  (`... WHERE seats > 0 AND active = true`), so it holds under concurrency. Releasing works for inactive flights.
- **Admin** (`/admin/flights`, needs an ADMIN JWT signed with `JWT_SECRET`; through the gateway at `/api/admin/flights`):
  - `GET /admin/flights`, `POST /admin/flights` (add), `PUT /admin/flights/{id}` (edit details; never touches the seats count)
  - `PUT /admin/flights/{id}/seats` with `{"availableSeats": n, "expectedAvailableSeats": m}`: compare-and-set.
    If a booking changed the count since the admin saw `m`, the answer is 409 and nothing is overwritten.
  - `PUT /admin/flights/{id}/active` with `{"active": false}`. There is no delete.
