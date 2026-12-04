# discovery-server (TripSaga)

Eureka service registry on **http://localhost:8761** (dashboard in the browser). Every other
service registers here under its `spring.application.name`; booking-service and the api-gateway
find services by that name instead of a fixed host and port. No database.

Start it **first**: `cd discovery-server; mvn spring-boot:run`. Services started before it keep
retrying and register once it is up (allow about 30 seconds).

Self-preservation is switched off so a stopped service disappears from the registry within
seconds, which keeps the "service down" demo honest.

Tests: `mvn test` (starts the server on a random port and checks `/eureka/apps`).
