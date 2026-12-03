package com.tripsaga.hotel;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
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
 * Every test creates its own hotel, so tests do not depend on each other or on the seed data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class HotelServiceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HotelRepository hotelRepository;

    @Autowired
    private HotelReservationRepository reservationRepository;

    @Autowired
    private HotelReservationService reservationService;

    // ---------- helpers ----------

    private Hotel newHotel(int rooms) {
        return hotelRepository.save(new Hotel("Test Hotel " + System.nanoTime(), "Goa",
                new BigDecimal("3000.00"), rooms));
    }

    private int roomsLeft(Long hotelId) {
        return hotelRepository.findById(hotelId).orElseThrow().getAvailableRooms();
    }

    private String reservationStatusInDb(Long reservationId) {
        return reservationRepository.findById(reservationId).orElseThrow().getStatus().name();
    }

    /** Calls the reserve endpoint, expects 201 + RESERVED, and returns the reservation id. */
    private long reserveOk(Long hotelId, long bookingId) throws Exception {
        String body = mockMvc.perform(post("/hotels/{id}/reservations", hotelId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":" + bookingId + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.reservationId")).longValue();
    }

    // ---------- read endpoints ----------

    @Test
    void listsHotels() throws Exception {
        newHotel(2);
        mockMvc.perform(get("/hotels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].name").exists());
    }

    @Test
    void getsOneHotel() throws Exception {
        Hotel hotel = newHotel(3);
        mockMvc.perform(get("/hotels/{id}", hotel.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableRooms").value(3));
    }

    @Test
    void unknownHotelIs404() throws Exception {
        mockMvc.perform(get("/hotels/{id}", 999999))
                .andExpect(status().isNotFound());
    }

    // ---------- reserve ----------

    @Test
    void reserveTakesOneRoomAndStoresReservation() throws Exception {
        Hotel hotel = newHotel(3);

        long reservationId = reserveOk(hotel.getId(), 101);

        assertEquals(2, roomsLeft(hotel.getId()));
        assertEquals("RESERVED", reservationStatusInDb(reservationId));
    }

    @Test
    void reserveOnSoldOutHotelIs409AndLeavesInventoryAtZero() throws Exception {
        Hotel hotel = newHotel(1);
        reserveOk(hotel.getId(), 201);

        mockMvc.perform(post("/hotels/{id}/reservations", hotel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":202}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").exists());

        assertEquals(0, roomsLeft(hotel.getId()));
    }

    @Test
    void reserveOnUnknownHotelIs404() throws Exception {
        mockMvc.perform(post("/hotels/{id}/reservations", 999999)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookingId\":301}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void reserveWithoutBookingIdIs400AndTakesNoRoom() throws Exception {
        Hotel hotel = newHotel(2);

        mockMvc.perform(post("/hotels/{id}/reservations", hotel.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        assertEquals(2, roomsLeft(hotel.getId()));
    }

    // ---------- release (the compensation) ----------

    @Test
    void releaseGivesTheRoomBack() throws Exception {
        Hotel hotel = newHotel(3);
        long reservationId = reserveOk(hotel.getId(), 401);
        assertEquals(2, roomsLeft(hotel.getId()));

        mockMvc.perform(post("/hotel-reservations/{id}/release", reservationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        assertEquals(3, roomsLeft(hotel.getId()));
        assertEquals("RELEASED", reservationStatusInDb(reservationId));
    }

    @Test
    void releasingTwiceOnlyGivesOneRoomBack() throws Exception {
        Hotel hotel = newHotel(3);
        long reservationId = reserveOk(hotel.getId(), 501);

        mockMvc.perform(post("/hotel-reservations/{id}/release", reservationId))
                .andExpect(status().isOk());
        mockMvc.perform(post("/hotel-reservations/{id}/release", reservationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        // 3 (start) -> 2 (reserved) -> 3 (released) -> still 3, NOT 4
        assertEquals(3, roomsLeft(hotel.getId()));
    }

    @Test
    void releaseOfUnknownReservationIs404() throws Exception {
        mockMvc.perform(post("/hotel-reservations/{id}/release", 999999))
                .andExpect(status().isNotFound());
    }

    @Test
    void releasedRoomCanBeReservedAgain() throws Exception {
        Hotel hotel = newHotel(1);
        long first = reserveOk(hotel.getId(), 601);
        mockMvc.perform(post("/hotel-reservations/{id}/release", first))
                .andExpect(status().isOk());

        reserveOk(hotel.getId(), 602);

        assertEquals(0, roomsLeft(hotel.getId()));
    }

    // ---------- concurrency ----------

    /**
     * Many simultaneous bookings for a hotel with 3 rooms. Whatever the timing, the room
     * counter must never go negative, and every successful reservation must be matched
     * by exactly one room taken.
     */
    @Test
    void simultaneousReservationsNeverOversell() throws Exception {
        Hotel hotel = newHotel(3);
        Long hotelId = hotel.getId();
        int attempts = 8;

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            long bookingId = 7000 + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    reservationService.reserve(hotelId, bookingId);
                    return true;
                } catch (Exception e) {
                    return false; // sold out (or a rolled-back attempt): no room was taken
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

        int remaining = roomsLeft(hotelId);
        long storedReservations = reservationRepository.findAll().stream()
                .filter(r -> r.getHotelId().equals(hotelId))
                .count();

        assertTrue(remaining >= 0, "room counter went negative: " + remaining);
        assertEquals(3, successes + remaining, "rooms taken must equal successful reservations");
        assertEquals(successes, storedReservations, "one stored reservation per success");
    }
}
