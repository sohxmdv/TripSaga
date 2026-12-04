# api-gateway (TripSaga)

The single public entry point, on **http://localhost:8080**. Spring Cloud Gateway (WebFlux) with
routes resolved through Eureka (`lb://service-name`). The `/api` prefix is stripped before forwarding.

| Public path | Methods | Forwarded to |
|---|---|---|
| `/api/flights`, `/api/flights/{id}` | GET | flight-service `/flights...` |
| `/api/hotels`, `/api/hotels/{id}` | GET | hotel-service `/hotels...` |
| `/api/bookings`, `/api/bookings/**` | GET, POST | booking-service `/bookings...` |
| `/api/auth/login`, `/api/auth/logout`, `/api/auth/me` | GET, POST | booking-service `/auth/...` |
| `/api/admin/flights`, `/api/admin/flights/{id}[/seats\|/active]` | GET, POST, PUT | flight-service `/admin/flights...` (checked first: `order=-1`) |
| `/api/admin/hotels`, `/api/admin/hotels/{id}[/rooms\|/active]` | GET, POST, PUT | hotel-service `/admin/hotels...` (checked first: `order=-1`) |
| `/api/admin/**` | GET, POST, PUT, DELETE | booking-service `/admin/...` (failure rules, all bookings, wallet reset) |
| `/api/wallet` | GET | booking-service `/wallet` (the caller's demo wallet) |

The gateway forwards the `Authorization: Bearer` header unchanged. **booking-service** checks the
token and the role: it returns 401 without a valid token and 403 for a USER on `/admin/**`.

The gateway checks the JWT itself first (`JwtAuthFilter`, using `JWT_SECRET` from the root `.env`):
signature, issuer, expiry and role. A request without a valid token gets 401 and a USER on
`/api/admin/**` gets 403, before any service is called. Public without a token: `POST
/api/auth/login`, `POST /api/auth/logout`, `GET /api/flights/**`, `GET /api/hotels/**`. Any
client-sent `X-User-*`, `X-Auth-*`, `X-Role*`, `X-Forwarded-User` or `X-Remote-User` header is
removed before routing.
There is no registration route (`/api/auth/register` is a 404).

**Not exposed** (404 at the gateway): flight/hotel reservation and release endpoints (including
`/api/flights/{id}/reservations` and `/api/hotels/{id}/reservations`, because the flight and hotel
patterns match exactly one path segment and GET only), and all payment and refund endpoints.
Only booking-service may call those, inside the cluster.

`EUREKA_URL` overrides the registry address (default `http://localhost:8761/eureka/`).

Start after discovery-server: `cd api-gateway; mvn spring-boot:run`. Just after start-up the gateway
may answer 503 for a few seconds until it has fetched the registry.

Tests: `mvn test` runs with Eureka disabled. A route that matches gets 503 (no instance known),
a path with no route gets 404: the tests use that difference to prove which paths are open and
which are blocked.
