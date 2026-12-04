# hotel-service (TripSaga)

Owns hotels, room inventory and hotel reservations. It knows nothing about flights, payments or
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

The database `hotel_db` is created automatically on first start.

## How `.env` is loaded

`application.properties` contains one line:

```
spring.config.import=optional:file:../.env[.properties]
```

Spring Boot reads that file as properties, and the datasource settings refer to `DB_USERNAME` and
`DB_PASSWORD`. The path is relative to the **working directory**, so the service must be started
with `hotel-service` as its working directory:

- `mvn spring-boot:run` run from the `hotel-service` folder: the plugin uses the module folder as the working directory.
- VS Code: the **Hotel Service** launch configuration sets `cwd` to `${workspaceFolder}/hotel-service`.

A real operating-system environment variable named `DB_USERNAME` or `DB_PASSWORD` overrides the
`.env` value. If `.env` is missing, the import is skipped silently (see Troubleshooting).

## Run it

```powershell
cd hotel-service
mvn spring-boot:run
```

It listens on **http://localhost:8082**. On first start it creates the tables and inserts three
demo hotels in Goa with 3, 2 and 1 rooms, so "sold out" is quick to show.

In VS Code you can instead use Run and Debug and pick **Hotel Service**.

## Run without MySQL (in-memory H2)

```powershell
cd hotel-service
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
```

No `.env` and no MySQL are needed. Data disappears when the app stops.

## Run the automated tests

```powershell
cd hotel-service
mvn test
```

The 12 tests start the real application on in-memory H2 and need neither `.env` nor MySQL. They
check: listing hotels, reserve takes a room, sold-out gives 409, unknown hotel gives 404, missing
bookingId gives 400, release gives the room back, releasing twice gives back only one room, a
released room can be reserved again, and many simultaneous reservations never oversell.

## Endpoints

| Method and path | Purpose | Success | Failure |
|---|---|---|---|
| `GET /hotels` | List hotels | 200 | |
| `GET /hotels/{id}` | One hotel | 200 | 404 |
| `POST /hotels/{id}/reservations` body `{"bookingId": 101}` | Reserve one room | 201 `{reservationId, status: "RESERVED"}` | 409 no rooms, 404 unknown hotel, 400 missing bookingId |
| `POST /hotel-reservations/{reservationId}/release` | Compensation: give the room back | 200 `{reservationId, status: "RELEASED"}` (also when already released) | 404 unknown reservation |

Errors come back as `{"status": 409, "message": "No rooms available on hotel 3"}`.

## Try it by hand

Windows PowerShell:

```powershell
Invoke-RestMethod http://localhost:8082/hotels
Invoke-RestMethod -Method Post -Uri http://localhost:8082/hotels/1/reservations -ContentType "application/json" -Body '{"bookingId":101}'
Invoke-RestMethod http://localhost:8082/hotels/1                                   # availableRooms is now 2
Invoke-RestMethod -Method Post -Uri http://localhost:8082/hotel-reservations/1/release   # back to 3
Invoke-RestMethod -Method Post -Uri http://localhost:8082/hotel-reservations/1/release   # again: still 3, not 4
```

macOS / Linux / Git Bash:

```bash
curl localhost:8082/hotels
curl -X POST localhost:8082/hotels/1/reservations -H "Content-Type: application/json" -d '{"bookingId":101}'
curl -X POST localhost:8082/hotel-reservations/1/release
```

Sold-out check (hotel 3 has one room): reserve it twice. The first returns 201, the second 409.
Postman works too: POST with a raw JSON body.

## The two safeguards

- **Atomic reserve:** "is a room free?" and "take it" are one SQL statement
  (`UPDATE ... SET available_rooms = available_rooms - 1 WHERE id = ? AND available_rooms > 0`).
  If it changes 0 rows the hotel is sold out, and two simultaneous bookings cannot both take the last room.
- **Idempotent release:** a reservation changes from `RESERVED` to `RELEASED` only once, and the room
  counter goes up only when that change really happened, so a repeated release cannot inflate the inventory.

## Troubleshooting

- `Access denied for user '${DB_USERNAME}'@'localhost'` (the text `${DB_USERNAME}` appears literally):
  the `.env` file was not found, so the placeholder was never replaced. Check that `.env` is in the
  repository root, is named exactly `.env`, and that the service was started from the `hotel-service`
  folder (or through the VS Code launch configuration).
- `Access denied for user 'your_name'@'localhost'` (a real name): the password in `.env` is wrong.
- `Communications link failure`: MySQL is not running, or not on port 3306.
- `Port 8082 was already in use`: another copy is running. Stop it, or change `server.port`.

## Scope note

There are no check-in/check-out dates: `price_per_night` is a flat displayed price. That keeps the
service to what the Saga demo needs.

## Search, availability and admin management

- `GET /hotels?city=` filters by city (case-insensitive exact match). The list includes inactive
  hotels with `"active": false`, so old bookings can still show them; the frontend marks them "Not available".
- **Seeding** is keyed by name and city: 8 demo hotels, and an existing database receives only the
  missing ones. Restarting never duplicates anything.
- **Reserving** an inactive or full hotel is refused (409) by the reserve UPDATE itself
  (`... WHERE rooms > 0 AND active = true`), so it holds under concurrency. Releasing works for inactive hotels.
- **Admin** (`/admin/hotels`, needs an ADMIN JWT signed with `JWT_SECRET`; through the gateway at `/api/admin/hotels`):
  - `GET /admin/hotels`, `POST /admin/hotels` (add), `PUT /admin/hotels/{id}` (edit details; never touches the rooms count)
  - `PUT /admin/hotels/{id}/rooms` with `{"availableRooms": n, "expectedAvailableRooms": m}`: compare-and-set.
    If a booking changed the count since the admin saw `m`, the answer is 409 and nothing is overwritten.
  - `PUT /admin/hotels/{id}/active` with `{"active": false}`. There is no delete.
