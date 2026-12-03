# flight-service (TripSaga)

Owns flights, seat inventory and flight reservations. It knows nothing about hotels, payments or
bookings: booking-service will call it over REST.

## What you need

- JDK 17 or newer
- Maven 3.9+ (or open the folder in IntelliJ / Eclipse / VS Code, which bring their own Maven)
- MySQL 8 running locally (or skip it and use the in-memory `h2` profile, see below)

## Run it with MySQL

1. Set your MySQL login. Either edit `src/main/resources/application.properties`, or set environment
   variables `DB_USERNAME` and `DB_PASSWORD`. The default is `root` / `root`.
   The database `flight_db` is created automatically.
2. Start the service:

```
mvn spring-boot:run
```

It listens on **http://localhost:8081**. On first start it creates the tables and inserts three
demo flights (Bengaluru -> Goa) with 3, 2 and 1 seats, so "sold out" is quick to show.

## Run it without MySQL (in-memory H2)

```
mvn spring-boot:run -Dspring-boot.run.profiles=h2
```

In Windows PowerShell, quote the option: `mvn spring-boot:run "-Dspring-boot.run.profiles=h2"`.
Data disappears when the app stops.

## Run the automated tests

```
mvn test
```

The 12 tests start the real application on in-memory H2 and check: listing flights, reserve takes a
seat, sold-out gives 409, unknown flight gives 404, missing bookingId gives 400, release gives the
seat back, releasing twice gives back only one seat, a released seat can be reserved again, and
many simultaneous reservations never oversell.

## Endpoints

| Method and path | Purpose | Success | Failure |
|---|---|---|---|
| `GET /flights` | List flights | 200 | |
| `GET /flights/{id}` | One flight | 200 | 404 |
| `POST /flights/{id}/reservations` body `{"bookingId": 101}` | Reserve one seat | 201 `{reservationId, status: "RESERVED"}` | 409 no seats, 404 unknown flight, 400 missing bookingId |
| `POST /flight-reservations/{reservationId}/release` | Compensation: give the seat back | 200 `{reservationId, status: "RELEASED"}` (also when already released) | 404 unknown reservation |

Errors come back as `{"status": 409, "message": "No seats available on flight 3"}`.

## Try it by hand

macOS / Linux / Git Bash:

```
curl localhost:8081/flights
curl -X POST localhost:8081/flights/1/reservations -H "Content-Type: application/json" -d '{"bookingId":101}'
curl localhost:8081/flights/1                                    # availableSeats is now 2
curl -X POST localhost:8081/flight-reservations/1/release        # seat goes back: 3
curl -X POST localhost:8081/flight-reservations/1/release        # again: still 3, not 4
```

Sold-out check (flight 3 has one seat):

```
curl -X POST localhost:8081/flights/3/reservations -H "Content-Type: application/json" -d '{"bookingId":201}'   # 201
curl -X POST localhost:8081/flights/3/reservations -H "Content-Type: application/json" -d '{"bookingId":202}'   # 409
```

Windows PowerShell (replace the curl lines above with these):

```
Invoke-RestMethod http://localhost:8081/flights
Invoke-RestMethod -Method Post -Uri http://localhost:8081/flights/1/reservations -ContentType "application/json" -Body '{"bookingId":101}'
Invoke-RestMethod -Method Post -Uri http://localhost:8081/flight-reservations/1/release
```

## How the two safeguards work (good to explain to faculty)

- **Atomic reserve.** "Is a seat free?" and "take it" are one SQL statement
  (`UPDATE ... SET available_seats = available_seats - 1 WHERE id = ? AND available_seats > 0`).
  If it changes 0 rows, the flight is sold out. Two simultaneous bookings cannot both take the last seat.
- **Idempotent release.** A reservation only changes from `RESERVED` to `RELEASED` once (also one
  SQL statement). The seat counter goes up only when that change really happened, so a repeated
  release call cannot inflate the inventory.

## Project layout

```
src/main/java/com/tripsaga/flight/
  FlightServiceApplication   entry point
  Flight, FlightReservation  the two tables
  ReservationStatus          RESERVED / RELEASED
  FlightRepository           atomic seat decrement / increment
  FlightReservationRepository  conditional RESERVED -> RELEASED
  FlightReservationService   reserve() and release() with the rules
  FlightController           the four endpoints
  GlobalExceptionHandler     maps errors to 404 / 409 / 400 JSON
  DataSeeder                 three demo flights on first start
src/test/java/.../FlightServiceIntegrationTest   the 12 tests
```

## Troubleshooting

- `Access denied for user 'root'`: wrong MySQL password. Set `DB_PASSWORD` or edit `application.properties`.
- `Communications link failure`: MySQL is not running, or not on port 3306.
- `Port 8081 was already in use`: change `server.port` in `application.properties`.
