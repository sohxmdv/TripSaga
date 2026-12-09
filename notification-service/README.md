# notification-service

Consumes booking outcome events (`booking.confirmed`, `booking.failed`) from RabbitMQ (`tripsaga.events` exchange, `notification.booking` queue with dead-letter queue `notification.booking.dlq`) and stores idempotent notifications in `notification_db`.

- Port: `8085`
- Endpoint: `GET /notifications` (optional `?bookingId=<id>`)
- Exposed through `api-gateway` as `GET /api/admin/notifications` (`ADMIN` role required).
