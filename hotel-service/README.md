# hotel-service (TripSaga)

Owns hotels, room inventory and hotel reservations. It knows nothing about flights, payments or
bookings: booking-service will call it over REST. Same pattern as flight-service.

## What you need

- JDK 17 or newer
- Maven 3.9+ (or an IDE that brings its own)
- MySQL 8 running locally (or use the in-memory `h2` profile, see below)

## Run it with MySQL

1. Set your MySQL login: edit `src/main/resources/application.properties`, or set the environment
   variables `DB_USERNAME` and `DB_PASSWORD` (default `root` / `root`).
   The database `hotel_db` is created automatically.
2. Start the service:

```
mvn spring-boot:run
```

It listens on **http://localhost:8082** (flight-service uses 8081). On first start it creates the
tables and inserts three demo hotels in Goa with 3, 2 and 1 rooms.

## Run it without MySQL (in-memory H2)

```
mvn spring-boot:run -Dspring-boot.run.profiles=h2
```

In PowerShell, quote the option: `mvn spring-boot:run "-Dspring-boot.run.profiles=h2"`.

## Run the automated tests

```
mvn test
```

The 12 tests run the real application on in-memory H2.

## Endpoints

| Method and path | Purpose | Success | Failure |
|---|---|---|---|
| `GET /hotels` | List hotels | 200 | |
| `GET /hotels/{id}` | One hotel | 200 | 404 |
| `POST /hotels/{id}/reservations` body `{"bookingId": 101}` | Reserve one room | 201 `{reservationId, status: "RESERVED"}` | 409 no rooms, 404 unknown hotel, 400 missing bookingId |
| `POST /hotel-reservations/{reservationId}/release` | Compensation: give the room back | 200 `{reservationId, status: "RELEASED"}` (also when already released) | 404 unknown reservation |

Errors come back as `{"status": 409, "message": "No rooms available on hotel 3"}`.

## Try it by hand

```
curl localhost:8082/hotels
curl -X POST localhost:8082/hotels/1/reservations -H "Content-Type: application/json" -d "{\"bookingId\":101}"
curl localhost:8082/hotels/1                                      # availableRooms is now 2
curl -X POST localhost:8082/hotel-reservations/1/release          # room goes back: 3
curl -X POST localhost:8082/hotel-reservations/1/release          # again: still 3, not 4
```

Sold-out check (hotel 3 has one room): reserve it twice. The first returns 201, the second 409.

## The two safeguards

- **Atomic reserve:** "is a room free?" and "take it" are one SQL statement, so two simultaneous
  bookings cannot both take the last room.
- **Idempotent release:** a reservation changes from `RESERVED` to `RELEASED` only once; the room
  counter goes up only when that change really happened.

## Scope notes

No check-in/check-out dates: `price_per_night` is a flat displayed price. That keeps the service to
what the Saga demo needs.
