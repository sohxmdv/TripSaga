package com.tripsaga.hotel;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Inserts three demo hotels in Goa on first start (only when the table is empty).
 * Room counts are deliberately small (3, 2, 1) so "sold out" is quick to demonstrate.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final HotelRepository hotelRepository;

    public DataSeeder(HotelRepository hotelRepository) {
        this.hotelRepository = hotelRepository;
    }

    @Override
    public void run(String... args) {
        if (hotelRepository.count() > 0) {
            return;
        }
        hotelRepository.saveAll(List.of(
                new Hotel("Sea Breeze Resort", "Goa", new BigDecimal("3500.00"), 3),
                new Hotel("Palm Grove Hotel", "Goa", new BigDecimal("2800.00"), 2),
                new Hotel("Sunset Beach Inn", "Goa", new BigDecimal("4200.00"), 1)
        ));
    }
}
