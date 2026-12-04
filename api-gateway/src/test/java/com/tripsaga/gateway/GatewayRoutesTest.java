package com.tripsaga.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Eureka is disabled in tests, so no instance is known for any lb:// route:
 * a request that MATCHES a route gets 503 (no instance), one that matches NO route gets 404.
 * That difference proves which paths are exposed and which are blocked.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class GatewayRoutesTest {

    @Autowired
    private WebTestClient client;

    @Autowired
    private org.springframework.cloud.gateway.route.RouteLocator routes;

    /** Sent with a valid ADMIN token, so JwtAuthFilter lets it through and only routing decides. */
    private void expect(String method, String path, HttpStatus status) {
        client.method(org.springframework.http.HttpMethod.valueOf(method)).uri(path)
                .header("Authorization", "Bearer " + JwtAuthFilterTest.admin())
                .exchange().expectStatus().isEqualTo(status);
    }

    @Test
    void publicRoutesAreMatched() {
        expect("GET", "/api/flights", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/flights/1", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/hotels", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/hotels/1", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/bookings", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/bookings/1", HttpStatus.SERVICE_UNAVAILABLE);
        expect("POST", "/api/bookings", HttpStatus.SERVICE_UNAVAILABLE);
        expect("POST", "/api/auth/login", HttpStatus.SERVICE_UNAVAILABLE);
        expect("POST", "/api/auth/register", HttpStatus.SERVICE_UNAVAILABLE);
        expect("POST", "/api/auth/logout", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/auth/me", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/admin/failure-rules", HttpStatus.SERVICE_UNAVAILABLE);
        expect("PUT", "/api/admin/failure-rules", HttpStatus.SERVICE_UNAVAILABLE);
        expect("DELETE", "/api/admin/failure-rules", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/admin/bookings", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/admin/bookings/1", HttpStatus.SERVICE_UNAVAILABLE);
        expect("POST", "/api/admin/wallets/someone/reset", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/wallet", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/flights?origin=Mumbai&destination=Goa", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/hotels?city=Goa", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/admin/flights", HttpStatus.SERVICE_UNAVAILABLE);
        expect("POST", "/api/admin/flights", HttpStatus.SERVICE_UNAVAILABLE);
        expect("PUT", "/api/admin/flights/1", HttpStatus.SERVICE_UNAVAILABLE);
        expect("PUT", "/api/admin/flights/1/seats", HttpStatus.SERVICE_UNAVAILABLE);
        expect("PUT", "/api/admin/hotels/1/active", HttpStatus.SERVICE_UNAVAILABLE);
        expect("PUT", "/api/admin/hotels/1/rooms", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/me/payments", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/me/payments/5", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/me/wallet", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/admin/payments?status=REFUNDED", HttpStatus.SERVICE_UNAVAILABLE);
        expect("GET", "/api/admin/payments/5", HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void adminInventoryRoutes_goToTheInventoryServices() {
        org.springframework.cloud.gateway.route.RouteLocator locator = routes;
        java.util.Map<String, String> uris = new java.util.HashMap<>();
        locator.getRoutes().toStream().forEach(r -> uris.put(r.getId(), r.getUri().toString()));
        org.junit.jupiter.api.Assertions.assertEquals("lb://flight-service", uris.get("admin-flights"));
        org.junit.jupiter.api.Assertions.assertEquals("lb://hotel-service", uris.get("admin-hotels"));
        org.junit.jupiter.api.Assertions.assertEquals("lb://payment-service", uris.get("admin-payments"));
        org.junit.jupiter.api.Assertions.assertEquals("lb://payment-service", uris.get("my-payments"));
        // ordered before the general booking-service admin route
        java.util.List<String> order = locator.getRoutes().map(r -> r.getId()).collectList().block();
        org.junit.jupiter.api.Assertions.assertTrue(order.indexOf("admin-flights") < order.indexOf("admin"));
        org.junit.jupiter.api.Assertions.assertTrue(order.indexOf("admin-hotels") < order.indexOf("admin"));
        org.junit.jupiter.api.Assertions.assertTrue(order.indexOf("admin-payments") < order.indexOf("admin"));
    }

    @Test
    void internalEndpointsAreBlocked() {
        expect("POST", "/api/flights/1/reservations", HttpStatus.NOT_FOUND);
        expect("POST", "/api/hotels/1/reservations", HttpStatus.NOT_FOUND);
        expect("POST", "/api/flight-reservations/1/release", HttpStatus.NOT_FOUND);
        expect("POST", "/api/hotel-reservations/1/release", HttpStatus.NOT_FOUND);
        expect("POST", "/api/payments", HttpStatus.NOT_FOUND);
        expect("POST", "/api/payments/1/refunds", HttpStatus.NOT_FOUND);
        expect("GET", "/api/payments", HttpStatus.NOT_FOUND);
        expect("POST", "/api/me/payments", HttpStatus.NOT_FOUND);       // read-only
        expect("GET", "/api/me/payments/1/refunds", HttpStatus.NOT_FOUND);
        expect("GET", "/api/wallets/1", HttpStatus.NOT_FOUND);
        expect("POST", "/api/flights/1", HttpStatus.NOT_FOUND);   // flights are read-only
        expect("DELETE", "/api/bookings/1", HttpStatus.NOT_FOUND);
        expect("GET", "/flights", HttpStatus.NOT_FOUND);          // only /api/** is routed
        expect("POST", "/api/wallet", HttpStatus.NOT_FOUND);       // read-only
        expect("GET", "/api/wallets/1", HttpStatus.NOT_FOUND);     // payment-service wallets stay internal
        expect("POST", "/api/wallets/1/reset", HttpStatus.NOT_FOUND);
        expect("POST", "/admin/failure-rules", HttpStatus.NOT_FOUND);
    }
}
