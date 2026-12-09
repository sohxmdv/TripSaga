# TripSaga

Book a flight and a hotel in **one checkout with one payment**. booking-service runs an
**orchestration Saga**: reserve flight -> reserve hotel -> pay -> confirm. If any step fails, the
completed steps are undone in reverse order (refund, release room, release seat).

| Service | Port | Owns |
|---|---|---|
| discovery-server (Eureka) | 8761 | |
| flight-service | 8081 | `flight_db` |
| hotel-service | 8082 | `hotel_db` |
| payment-service | 8083 | `payment_db` |
| booking-service | 8084 | `booking_db`: bookings, step log, users, failure rules |
| notification-service | 8085 | `notification_db`: async booking notifications |
| api-gateway | 8080 | the only public entry point (`/api/...`) |
| frontend (Vite) | 5173 | React UI |
| RabbitMQ (Docker) | 15672 (UI) | `tripsaga.events` exchange, `notification.booking` queue |

Each service has its own README with details.

## Setup

Copy `.env.example` to `.env` in the repository root and fill in your own values. Never commit `.env`.

- `DB_USERNAME`, `DB_PASSWORD`: your MySQL login.
- `SEED_USER_USERNAME`, `SEED_USER_PASSWORD`: the traveller account (role USER).
- `SEED_ADMIN_USERNAME`, `SEED_ADMIN_PASSWORD`: the admin account (role ADMIN).
- `RABBITMQ_HOST` (default `localhost`, `rabbitmq` in Compose), `RABBITMQ_USER`, `RABBITMQ_PASSWORD`: RabbitMQ connection for async booking events.

booking-service creates or updates the two accounts at startup and stores BCrypt hashes only.
Anyone can **create an account** on the sign-in page (`/signup`, `POST /api/auth/register`). Accounts are stored in the `app_user` table with a BCrypt hash, always get the traveller role (never admin), need a unique username (3 to 30 letters, digits, `.`, `-` or `_`, case ignored) and a password of at least 8 characters, and are signed in straight away. Admins still come only from `.env`. There is no password reset.

## Run (PowerShell, one window per service, in this order)

```powershell
cd discovery-server; mvn spring-boot:run
cd flight-service;   mvn spring-boot:run
cd hotel-service;    mvn spring-boot:run
cd payment-service;  mvn spring-boot:run
cd booking-service;  mvn spring-boot:run
cd api-gateway;      mvn spring-boot:run
cd frontend; npm install; npm run dev        # http://localhost:5173
```

Without MySQL, add `"-Dspring-boot.run.profiles=h2"` to the four data services. Data then lives
in memory and is reset on every restart.

## Docker

Run the full stack (MySQL 8, Eureka, all microservices, API gateway, and Nginx-served frontend) in containers with Docker Compose.

**Prerequisites**

- Docker Desktop (or Docker Engine with Docker Compose v2+) with at least ~6 GB of RAM available to containers.
- A root `.env` file copied from `.env.example` with `DB_USERNAME=root`, a `DB_PASSWORD`, `SEED_USER_*`, `SEED_ADMIN_*`, and a `JWT_SECRET` of at least 32 bytes.

**Start the stack**

```powershell
docker compose up --build -d
```

Wait until all containers report `healthy` in `docker compose ps`. Services start in dependency order: `mysql` and `discovery-server` -> the four domain services -> `api-gateway` -> `frontend`.

**Open the app**

- Web UI: http://localhost:5173 (Nginx serves the built React app and proxies `/api` to `api-gateway:8080`).
- API gateway (optional direct access): http://localhost:8080/api/...
- RabbitMQ Management UI: http://localhost:15672

**Async event flow & resilience demos**

After a booking reaches `CONFIRMED` or `FAILED`, `booking-service` publishes a user-safe JSON event (`booking.confirmed` / `booking.failed`) to the `tripsaga.events` topic exchange (best-effort, 2s timeout). `notification-service` consumes from `notification.booking` (DLQ: `notification.booking.dlq`), stores idempotent rows in `notification_db`, and exposes them at `GET /api/admin/notifications` (`ADMIN` only).

1. **Consumer down**: `docker compose stop notification-service`, make a booking (still `CONFIRMED`), check queued message with `docker compose exec rabbitmq rabbitmqctl list_queues name messages`, then `docker compose start notification-service` and verify the notification appears.
2. **Broker down**: `docker compose stop rabbitmq`, make a booking (still completes normally; `booking-service` logs a `WARN`), then `docker compose start rabbitmq`.

**View logs**

Container logs are managed by Docker (not written to `logs/`):

```powershell
docker compose logs -f
docker compose logs <service>
```

**Stop and reset**

```powershell
docker compose down        # stop containers, keep MySQL volume
docker compose down -v     # stop containers and wipe MySQL data (mysql_data)
```

## Kubernetes (Minikube)

Deploy the full stack (MySQL StatefulSet, RabbitMQ, Eureka, all microservices, API Gateway, and Frontend) to Minikube using `k8s/` and Kustomize:

```powershell
minikube start --driver=docker --cpus=4 --memory=6144
powershell -ExecutionPolicy Bypass -File scripts\minikube-deploy.ps1
kubectl port-forward -n tripsaga svc/frontend 5173:80
```

See [k8s/README.md](k8s/README.md) for verification, RabbitMQ/notification checks, resilience demos, and troubleshooting.

## Demo script

Start with fresh inventory: run on the h2 profile, or reset `flight_db` and `hotel_db` (see below).

**In the browser**

1. Sign in as the admin. On **Failure controls**, confirm "No active rules". Open **Inventory** and note the counts.
2. Sign out and sign in as the traveller. **Book a trip**: choose AI-101 and Sea Breeze Resort, then pay with `4111 1111 1111 1111`. The journey runs forward and ends on a boarding pass.
3. Book again with a card ending in **0000**. This is a real decline from payment-service: the marker stops at Payment, then retraces (release room, release seat). The page says "You were not charged."
4. As the admin, switch on **Fail after payment** and book as the traveller. The trip is charged, then refunded, and both reservations are released. The traveller sees an ordinary failure; **All bookings** shows it as *Simulated (admin rule)*.
5. As the admin, switch on **Fail hotel** for one hotel and **Decline every payment**. A booking at that hotel fails at the hotel, because the first matching step wins. Then press **Reset all**.
6. Sold out: book UK-303 (1 seat) once, then try again. The flight now shows *Sold out* and can't be chosen. Through the API, the second attempt fails with HTTP 409 "No seats available", and nothing is held.
7. Check **Inventory**: every failed booking has put back what it took.

**Scripted, through the gateway**

```powershell
powershell -ExecutionPolicy Bypass -File scripts\demo-gateway.ps1
```

The script checks:

- 401 without a token and 403 for a user on admin endpoints.
- Internal reserve, release and payment endpoints are blocked at the gateway.
- Success, then each admin rule (fail flight, fail hotel, decline payments, fail after payment).
- With several rules on, the first matching step fails; then reset all.
- A real declined card, and a real sold-out flight and hotel.
- After every failure, inventory is restored, compensation ran in reverse order, and the user's view never reveals a simulation.
- A user's list contains only their own bookings.

It reads the logins from the `SEED_*` variables if they are set in the shell, otherwise it
prompts, and prints no secrets. It books real seats, so run it on fresh inventory.

## Resetting data (MySQL)

The schema is created and updated automatically (`ddl-auto=update`). To start from clean data:

```powershell
mysql -u <your_user> -p -e "DROP DATABASE booking_db; DROP DATABASE flight_db; DROP DATABASE hotel_db; DROP DATABASE payment_db;"
```

Each database is recreated and seeded on the next start.

## Inventory

8 demo flights (Bengaluru, Mumbai, Delhi and Chennai to Goa, Jaipur and Kochi) and 8 hotels (Goa, Jaipur,
Kochi, Mumbai). An existing database receives the missing ones on start, without duplicates. Travellers
can filter flights by route and hotels by city; the hotel list starts at the flight's destination and
warns when the chosen hotel is elsewhere. Admins manage inventory under **Inventory**: add, edit, set
seats and rooms left, and take items off sale (nothing is ever deleted).

## Demo wallet

Each user gets a demo wallet in payment-service, created on first use with `WALLET_START_BALANCE` (default 20000). On the review step, choose **Demo wallet** instead of a card. If the balance doesn't cover the trip, the option is disabled. A refund, for example from the "fail after payment" rule, credits the wallet exactly once. An admin can reset a wallet in **Failure controls > Demo wallet**. See `docs/wallet-proposal.md`.

## Payments

No real money moves: cards are never charged, and the wallet holds pretend rupees. The mock rules are unchanged: a card ending in 0000 is declined, and a wallet that does not cover the total is declined.

- **One successful charge per booking.** If a booking is paid again, including simultaneous requests, the payment-service returns the original charge (`replayed: true`) instead of charging a second time. A request for a different amount or method on a booking that is already charged gets 409. A declined attempt does not block a retry. A refunded booking is never charged again; the refunded payment is returned instead.
- **Each payment record** has a reference (`PAY-XXXXXXXX`), method, amount, status, reason, created and updated times, and a history of CHARGED / DECLINED / REFUNDED events. Card payments store only the last four digits.
- **Travellers** see **Payments**: their transactions, the wallet balance, and a ledger showing the balance after each movement. Each receipt shows its refund trail, and every trip links to its receipt.
- **Admins** see **Payments**: every transaction, with filters for status, method, traveller, trip and dates, plus totals for charged, refunded, net and declined.
- **Read-only gateway routes:**
  - `GET /api/me/payments`, `/api/me/payments/{id}` and `/api/me/wallet` (owner from the token)
  - `GET /api/admin/payments` and `/api/admin/payments/{id}` (ADMIN only)
  - Charging and refunding stay internal.

**Upgrading an existing MySQL database.** `ddl-auto=update` adds the new columns and the `payment_event` table. On start, payments made before this version get a `PAY-L{id}` reference. They have no owner or history, so they appear only in the admin view. Wallet resets are not ledger rows; the wallet shows the time of the last reset instead. No reset is needed.
