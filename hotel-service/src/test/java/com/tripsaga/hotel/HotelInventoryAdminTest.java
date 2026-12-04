package com.tripsaga.hotel;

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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seeding, city search, admin inventory management, and the reserve/admin races. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class HotelInventoryAdminTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private HotelRepository hotels;
    @Autowired private HotelReservationService reservations;
    @Autowired private HotelAdminController adminController;
    @Autowired private DataSeeder seeder;

    private Hotel newHotel(int rooms) {
        return hotels.save(new Hotel("Test Stay " + System.nanoTime(), "Pune", new BigDecimal("2000.00"), rooms));
    }

    private int rooms(Long id) {
        return hotels.findById(id).orElseThrow().getAvailableRooms();
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + TestJwt.admin()).contentType(MediaType.APPLICATION_JSON);
    }

    private long reserve(Long hotelId) throws Exception {
        String json = mockMvc.perform(post("/hotels/{id}/reservations", hotelId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookingId\":1}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.reservationId")).longValue();
    }

    @Test
    void seeding_hasEightDemoHotels_onceEach_andFillsOnlyGaps() throws Exception {
        assertEquals(8, DataSeeder.demoHotels().size());
        long before = hotels.count();
        seeder.run();
        assertEquals(before, hotels.count());
        for (Hotel h : DataSeeder.demoHotels()) {
            assertEquals(1, hotels.findAll().stream()
                    .filter(x -> x.getName().equals(h.getName()) && x.getCity().equals(h.getCity())).count(), h.getName());
        }
        Hotel gone = hotels.findAll().stream().filter(h -> h.getName().equals("Marine Drive Suites")).findFirst().orElseThrow();
        hotels.delete(gone);
        seeder.run();
        assertEquals(before, hotels.count());
    }

    @Test
    void search_filtersByCity_caseInsensitive() throws Exception {
        String json = mockMvc.perform(get("/hotels").param("city", "jaipur")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> cities = JsonPath.read(json, "$[*].city");
        assertTrue(cities.size() >= 2 && cities.stream().allMatch("Jaipur"::equals));
    }

    @Test
    void inactiveHotel_cannotBeReserved_butReleaseStillWorks() throws Exception {
        Hotel h = newHotel(2);
        long held = reserve(h.getId());
        mockMvc.perform(admin(put("/admin/hotels/{id}/active", h.getId())).content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(post("/hotels/{id}/reservations", h.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Hotel " + h.getId() + " is not available for booking"));
        assertEquals(1, rooms(h.getId()));
        mockMvc.perform(post("/hotel-reservations/{id}/release", held)).andExpect(status().isOk());
        assertEquals(2, rooms(h.getId()));
    }

    @Test
    void adminApi_needsAnAdminToken_andHasNoDelete() throws Exception {
        mockMvc.perform(get("/admin/hotels")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/hotels").header("Authorization", "Bearer " + TestJwt.user())
                .header("X-User-Role", "ADMIN")).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/hotels").header("Authorization", "Bearer "
                + TestJwt.sign(TestJwt.SECRET, "ADMIN", Instant.now().minusSeconds(5)))).andExpect(status().isUnauthorized());
        mockMvc.perform(admin(get("/admin/hotels"))).andExpect(status().isOk());
        mockMvc.perform(admin(delete("/admin/hotels/1"))).andExpect(status().is4xxClientError());
    }

    @Test
    void adminCanAddAndEdit_editNeverTouchesRooms_andInputIsValidated() throws Exception {
        String body = "{\"name\":\"Lake View\",\"city\":\"Udaipur\",\"pricePerNight\":3300,\"availableRooms\":4}";
        String json = mockMvc.perform(admin(post("/admin/hotels")).content(body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(json, "$.id")).longValue();
        mockMvc.perform(admin(post("/admin/hotels")).content(body.replace("Lake View", "lake view")))
                .andExpect(status().isConflict());
        reserve(id);
        mockMvc.perform(admin(put("/admin/hotels/{id}", id)).content(body.replace("3300", "3500").replace("\"availableRooms\":4", "\"availableRooms\":50")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pricePerNight").value(3500))
                .andExpect(jsonPath("$.availableRooms").value(3));
        for (String b : new String[]{"{}", "{\"name\":\"X\",\"city\":\"Y\",\"pricePerNight\":-1,\"availableRooms\":1}",
                "{\"name\":\"X\",\"city\":\"Y\",\"pricePerNight\":10,\"availableRooms\":1001}"}) {
            mockMvc.perform(admin(post("/admin/hotels")).content(b)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void staleRoomEdit_is409_andTheReservationIsKept() throws Exception {
        Hotel h = newHotel(5);
        reserve(h.getId());
        mockMvc.perform(admin(put("/admin/hotels/{id}/rooms", h.getId()))
                        .content("{\"availableRooms\":9,\"expectedAvailableRooms\":5}"))
                .andExpect(status().isConflict());
        assertEquals(4, rooms(h.getId()));
        mockMvc.perform(admin(put("/admin/hotels/{id}/rooms", h.getId()))
                        .content("{\"availableRooms\":9,\"expectedAvailableRooms\":4}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availableRooms").value(9));
    }

    @Test
    void concurrentReservationsAndAdminTopUps_loseNothing() throws Exception {
        Long id = newHotel(6).getId();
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
        Future<?> admin = pool.submit(() -> {
            start.await();
            int done = 0;
            while (done < topUps) {
                int seen = rooms(id);
                try {
                    adminController.setRooms(id, new HotelAdminController.RoomsInput(seen + added, seen));
                    done++;
                } catch (ConflictException e) {
                    // a booking got in first: read again and retry
                }
            }
            return null;
        });
        start.countDown();
        int ok = 0;
        for (Future<Boolean> r : results) if (r.get(30, TimeUnit.SECONDS)) ok++;
        admin.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(6 + topUps * added - ok, rooms(id));
    }
}
