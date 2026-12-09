package com.tripsaga.notification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class NotificationServiceTest {

    @Autowired
    private BookingEventListener listener;

    @Autowired
    private NotificationRepository repository;

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    @Test
    void consumerStoresNotificationIdempotentlyAndGetReturnsIt() throws Exception {
        BookingEvent event = new BookingEvent(
                42L, "alice", "CONFIRMED", new BigDecimal("7200.00"),
                1L, 2L, "Booking confirmed", "2026-12-09T18:00:00Z");

        listener.onBookingEvent(event);
        listener.onBookingEvent(event);

        assertEquals(1, repository.count());

        mockMvc.perform(get("/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].bookingId").value(42))
                .andExpect(jsonPath("$[0].owner").value("alice"))
                .andExpect(jsonPath("$[0].type").value("CONFIRMED"));

        mockMvc.perform(get("/notifications").param("bookingId", "42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }
}
