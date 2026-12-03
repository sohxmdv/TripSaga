package com.tripsaga.flight;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Inserts three demo flights on first start (only when the table is empty).
 * Seat counts are deliberately small (3, 2, 1) so "sold out" is quick to demonstrate.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final FlightRepository flightRepository;

    public DataSeeder(FlightRepository flightRepository) {
        this.flightRepository = flightRepository;
    }

    @Override
    public void run(String... args) {
        if (flightRepository.count() > 0) {
            return;
        }
        LocalDate travelDate = LocalDate.now().plusDays(7);
        flightRepository.saveAll(List.of(
                new Flight("AI-101", "Bengaluru", "Goa",
                        LocalDateTime.of(travelDate, LocalTime.of(7, 30)),
                        new BigDecimal("4500.00"), 3),
                new Flight("6E-202", "Bengaluru", "Goa",
                        LocalDateTime.of(travelDate, LocalTime.of(13, 15)),
                        new BigDecimal("3999.00"), 2),
                new Flight("UK-303", "Bengaluru", "Goa",
                        LocalDateTime.of(travelDate, LocalTime.of(19, 45)),
                        new BigDecimal("5200.00"), 1)
        ));
    }
}
