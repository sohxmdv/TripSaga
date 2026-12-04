package com.tripsaga.flight;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seeding, search, admin inventory management, and the reserve/admin races. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class FlightInventoryAdminTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FlightRepository flights;
    @Autowired private FlightReservationService reservations;
    @Autowired private DataSeeder seeder;
    @Autowired private FlightAdminController adminController;

    private Flight newFlight(int seats) {
        return flights.save(new Flight("TS-" + (System.nanoTime() % 10000), "Pune", "Nagpur",
                LocalDateTime.now().plusDays(3), new BigDecimal("4000.00"), seats));
    }

    private int seats(Long id) {
        return flights.findById(id).orElseThrow().getAvailableSeats();
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + TestJwt.admin()).contentType(MediaType.APPLICATION_JSON);
    }

    private long reserve(Long flightId) throws Exception {
        String json = mockMvc.perform(post("/flights/{id}/reservations", flightId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookingId\":1}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.reservationId")).longValue();
    }

    // ---------- seeding ----------

    @Test
    void seeding_hasEightDemoFlights_onceEach_andRerunAddsNothing() throws Exception {
        List<String> numbers = DataSeeder.demoFlights().stream().map(Flight::getFlightNumber).toList();
        assertEquals(8, numbers.size());
        long before = flights.count();
        seeder.run();
        seeder.run();
        assertEquals(before, flights.count());
        for (String n : numbers) {
            assertEquals(1, flights.findAll().stream().filter(f -> f.getFlightNumber().equals(n)).count(), n);
        }
    }

    @Test
    void seeding_anExistingDatabase_addsOnlyWhatIsMissing() throws Exception {
        Flight sg = flights.findAll().stream().filter(f -> f.getFlightNumber().equals("SG-808")).findFirst().orElseThrow();
        flights.delete(sg); // as if the database came from before the new demo data
        long before = flights.count();
        seeder.run();
        assertEquals(before + 1, flights.count());
        assertTrue(flights.existsByFlightNumberIgnoreCase("SG-808"));
    }

    // ---------- search ----------

    @Test
    void search_filtersByRoute_caseInsensitive() throws Exception {
        String json = mockMvc.perform(get("/flights").param("origin", "mumbai").param("destination", "GOA"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> numbers = JsonPath.read(json, "$[*].flightNumber");
        assertTrue(numbers.contains("6E-404"));
        assertTrue(JsonPath.<List<String>>read(json, "$[*].origin").stream().allMatch("Mumbai"::equals));
        assertTrue(JsonPath.<List<String>>read(json, "$[*].destination").stream().allMatch("Goa"::equals));
        mockMvc.perform(get("/flights").param("destination", "Atlantis")).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/flights")).andExpect(jsonPath("$[0].active").isBoolean());
    }

    // ---------- active / inactive ----------

    @Test
    void inactiveFlight_cannotBeReserved_butReleaseStillWorks() throws Exception {
        Flight f = newFlight(3);
        long held = reserve(f.getId());
        mockMvc.perform(admin(put("/admin/flights/{id}/active", f.getId())).content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/flights/{id}/reservations", f.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Flight " + f.getId() + " is not available for booking"));
        assertEquals(2, seats(f.getId()));

        mockMvc.perform(post("/flight-reservations/{id}/release", held)).andExpect(status().isOk());
        assertEquals(3, seats(f.getId()), "release puts the seat back even on an inactive flight");

        mockMvc.perform(admin(put("/admin/flights/{id}/active", f.getId())).content("{\"active\":true}"))
                .andExpect(status().isOk());
        reserve(f.getId());
    }

    // ---------- admin API ----------

    @Test
    void adminApi_needsAnAdminToken() throws Exception {
        mockMvc.perform(get("/admin/flights")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/flights").header("Authorization", "Bearer " + TestJwt.user()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/flights").header("Authorization", "Bearer " + TestJwt.user())
                .header("X-User-Role", "ADMIN")).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/flights").header("Authorization", "Bearer "
                + TestJwt.sign(TestJwt.SECRET, "ADMIN", Instant.now().minusSeconds(5)))).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/flights").header("Authorization", "Bearer "
                + TestJwt.sign("another-secret-0123456789-0123456789", "ADMIN", Instant.now().plusSeconds(600))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(admin(get("/admin/flights"))).andExpect(status().isOk());
        mockMvc.perform(admin(delete("/admin/flights/1"))).andExpect(status().is4xxClientError()); // no hard delete
    }

    @Test
    void adminCanAddAndEdit_editNeverTouchesSeats() throws Exception {
        String body = "{\"flightNumber\":\"qp-1201\",\"origin\":\"Pune\",\"destination\":\"Goa\","
                + "\"departureTime\":\"2030-01-05T10:00:00\",\"price\":2999.50,\"availableSeats\":12}";
        String json = mockMvc.perform(admin(post("/admin/flights")).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.flightNumber").value("QP-1201"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(json, "$.id")).longValue();
        mockMvc.perform(admin(post("/admin/flights")).content(body)).andExpect(status().isConflict());

        reserve(id); // 11 left
        mockMvc.perform(admin(put("/admin/flights/{id}", id)).content(body.replace("2999.50", "3100").replace("12", "99")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(3100))
                .andExpect(jsonPath("$.availableSeats").value(11));
    }

    @Test
    void adminInput_isValidated() throws Exception {
        String[] bad = {
                "{}",
                "{\"flightNumber\":\"AI-9\",\"origin\":\"Goa\",\"destination\":\"goa\",\"departureTime\":\"2030-01-01T10:00:00\",\"price\":10,\"availableSeats\":1}",
                "{\"flightNumber\":\"AI-9\",\"origin\":\"A\",\"destination\":\"B\",\"departureTime\":\"2030-01-01T10:00:00\",\"price\":0,\"availableSeats\":1}",
                "{\"flightNumber\":\"AI-9\",\"origin\":\"A\",\"destination\":\"B\",\"departureTime\":\"2030-01-01T10:00:00\",\"price\":10,\"availableSeats\":-1}",
                "{\"flightNumber\":\"not a number\",\"origin\":\"A\",\"destination\":\"B\",\"departureTime\":\"2030-01-01T10:00:00\",\"price\":10,\"availableSeats\":1}",
        };
        for (String b : bad) {
            mockMvc.perform(admin(post("/admin/flights")).content(b)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(admin(post("/admin/flights")).content("not json")).andExpect(status().isBadRequest());
        mockMvc.perform(admin(put("/admin/flights/999999/active")).content("{\"active\":true}")).andExpect(status().isNotFound());
    }

    // ---------- seat counts: compare-and-set ----------

    @Test
    void staleSeatEdit_is409_andTheReservationIsKept() throws Exception {
        Flight f = newFlight(5);
        // admin opened the page at 5 ...
        reserve(f.getId()); // ... a booking takes one: 4
        mockMvc.perform(admin(put("/admin/flights/{id}/seats", f.getId()))
                        .content("{\"availableSeats\":10,\"expectedAvailableSeats\":5}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Seats changed to 4 while you were editing. Check and try again."));
        assertEquals(4, seats(f.getId()));
        mockMvc.perform(admin(put("/admin/flights/{id}/seats", f.getId()))
                        .content("{\"availableSeats\":10,\"expectedAvailableSeats\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availableSeats").value(10));
        mockMvc.perform(admin(put("/admin/flights/{id}/seats", f.getId())).content("{\"availableSeats\":10}"))
                .andExpect(status().isBadRequest());
    }

    /** Bookings and an admin adding seats at the same moment: no count is lost either way. */
    @Test
    void concurrentReservationsAndAdminTopUps_loseNothing() throws Exception {
        Flight f = newFlight(6);
        Long id = f.getId();
        int bookers = 10, topUps = 3, added = 4;
        ExecutorService pool = Executors.newFixedThreadPool(bookers + 1);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < bookers; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try { reservations.reserve(id, 1L); return true; } catch (Exception e) { return false; }
            }));
        }
        Future<Integer> admin = pool.submit(() -> {
            start.await();
            int done = 0, conflicts = 0;
            while (done < topUps) {
                int seen = seats(id);
                try {
                    adminController.setSeats(id, new FlightAdminController.SeatsInput(seen + added, seen));
                    done++;
                } catch (ConflictException e) {
                    conflicts++; // a booking got in first: read again and retry, like the UI does
                }
            }
            return conflicts;
        });
        start.countDown();
        int ok = 0;
        for (Future<Boolean> r : results) if (r.get(30, TimeUnit.SECONDS)) ok++;
        admin.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(6 + topUps * added - ok, seats(id), "every reservation and every top-up counted once");
        assertFalse(seats(id) < 0);
    }
}
