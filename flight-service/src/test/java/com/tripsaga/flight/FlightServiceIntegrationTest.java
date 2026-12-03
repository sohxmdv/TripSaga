package com.tripsaga.flight;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the real application against an in-memory H2 database (profile "h2").
 * Every test creates its own flight, so tests do not depend on each other or on the seed data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class FlightServiceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FlightRepository flightRepository;

    @Autowired
    private FlightReservationRepository reservationRepository;

    @Autowired
    private FlightReservationService reservationService;

    // ---------- helpers ----------

    private Flight newFlight(int seats) {
        return flightRepository.save(new Flight("TS-" + System.nanoTime(), "Bengaluru", "Goa",
                LocalDateTime.now().plusDays(3), new BigDecimal("4000.00"), seats));
    }

    private int seatsLeft(Long flightId) {
        return flightRepository.findById(flightId).orElseThrow().getAvailableSeats();
    }

    private String reservationStatusInDb(Long reservationId) {
        return reservationRepository.findById(reservationId).orElseThrow().getStatus().name();
    }

    /** Calls the reserve endpoint, expects 201 + RESERVED, and returns the reservation id. */
    private long reserveOk(Long flightId, long bookingId) throws Exception {
        String body = mockMvc.perform(post("/flights/{id}/reservations", flightId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + bookingId + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.reservationId")).longValue();
    }

    // ---------- read endpoints ----------

    @Test
    void listsFlights() throws Exception {
        newFlight(2);
        mockMvc.perform(get("/flights"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].flightNumber").exists());
    }

    @Test
    void getsOneFlight() throws Exception {
        Flight flight = newFlight(3);
        mockMvc.perform(get("/flights/{id}", flight.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableSeats").value(3));
    }

    @Test
    void unknownFlightIs404() throws Exception {
        mockMvc.perform(get("/flights/{id}", 999999))
                .andExpect(status().isNotFound());
    }

    // ---------- reserve ----------

    @Test
    void reserveTakesOneSeatAndStoresReservation() throws Exception {
        Flight flight = newFlight(3);

        long reservationId = reserveOk(flight.getId(), 101);

        assertEquals(2, seatsLeft(flight.getId()));
        assertEquals("RESERVED", reservationStatusInDb(reservationId));
    }

    @Test
    void reserveOnSoldOutFlightIs409AndLeavesInventoryAtZero() throws Exception {
        Flight flight = newFlight(1);
        reserveOk(flight.getId(), 201);

        mockMvc.perform(post("/flights/{id}/reservations", flight.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":202}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, seatsLeft(flight.getId()));
    }

    @Test
    void reserveOnUnknownFlightIs404() throws Exception {
        mockMvc.perform(post("/flights/{id}/reservations", 999999)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":301}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void reserveWithoutBookingIdIs400AndTakesNoSeat() throws Exception {
        Flight flight = newFlight(2);

        mockMvc.perform(post("/flights/{id}/reservations", flight.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        assertEquals(2, seatsLeft(flight.getId()));
    }

    // ---------- release (the compensation) ----------

    @Test
    void releaseGivesTheSeatBack() throws Exception {
        Flight flight = newFlight(3);
        long reservationId = reserveOk(flight.getId(), 401);
        assertEquals(2, seatsLeft(flight.getId()));

        mockMvc.perform(post("/flight-reservations/{id}/release", reservationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        assertEquals(3, seatsLeft(flight.getId()));
        assertEquals("RELEASED", reservationStatusInDb(reservationId));
    }

    @Test
    void releasingTwiceOnlyGivesOneSeatBack() throws Exception {
        Flight flight = newFlight(3);
        long reservationId = reserveOk(flight.getId(), 501);

        mockMvc.perform(post("/flight-reservations/{id}/release", reservationId))
                .andExpect(status().isOk());
        mockMvc.perform(post("/flight-reservations/{id}/release", reservationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        // 3 (start) -> 2 (reserved) -> 3 (released) -> still 3, NOT 4
        assertEquals(3, seatsLeft(flight.getId()));
    }

    @Test
    void releaseOfUnknownReservationIs404() throws Exception {
        mockMvc.perform(post("/flight-reservations/{id}/release", 999999))
                .andExpect(status().isNotFound());
    }

    @Test
    void releasedSeatCanBeReservedAgain() throws Exception {
        Flight flight = newFlight(1);
        long first = reserveOk(flight.getId(), 601);
        mockMvc.perform(post("/flight-reservations/{id}/release", first))
                .andExpect(status().isOk());

        reserveOk(flight.getId(), 602);

        assertEquals(0, seatsLeft(flight.getId()));
    }

    // ---------- concurrency ----------

    /**
     * Many simultaneous bookings for a flight with 3 seats. Whatever the timing, the seat
     * counter must never go negative, and every successful reservation must be matched
     * by exactly one seat taken.
     */
    @Test
    void simultaneousReservationsNeverOversell() throws Exception {
        Flight flight = newFlight(3);
        Long flightId = flight.getId();
        int attempts = 8;

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            long bookingId = 7000 + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    reservationService.reserve(flightId, bookingId);
                    return true;
                } catch (Exception e) {
                    return false; // sold out (or a rolled-back attempt): no seat was taken
                }
            }));
        }
        start.countDown();

        int successes = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) {
                successes++;
            }
        }
        pool.shutdown();

        int remaining = seatsLeft(flightId);
        long storedReservations = reservationRepository.findAll().stream()
                .filter(r -> r.getFlightId().equals(flightId))
                .count();

        assertTrue(remaining >= 0, "seat counter went negative: " + remaining);
        assertEquals(3, successes + remaining, "seats taken must equal successful reservations");
        assertEquals(successes, storedReservations, "one stored reservation per success");
    }
}
