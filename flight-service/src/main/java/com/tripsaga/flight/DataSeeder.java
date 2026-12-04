package com.tripsaga.flight;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Demo flights, inserted by flight number: a flight whose number already exists is left alone, so
 * an existing database gets only the new ones and restarting never duplicates anything. The first
 * three keep their small seat counts (3, 2, 1) for the sold-out demo; 6E-707 starts full.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final FlightRepository flightRepository;

    public DataSeeder(FlightRepository flightRepository) {
        this.flightRepository = flightRepository;
    }

    static List<Flight> demoFlights() {
        LocalDate d = LocalDate.now().plusDays(7);
        return List.of(
                flight("AI-101", "Bengaluru", "Goa", d, 7, 30, "4500.00", 3),
                flight("6E-202", "Bengaluru", "Goa", d, 13, 15, "3999.00", 2),
                flight("UK-303", "Bengaluru", "Goa", d, 19, 45, "5200.00", 1),
                flight("6E-404", "Mumbai", "Goa", d, 9, 10, "3200.00", 6),
                flight("AI-505", "Delhi", "Jaipur", d.plusDays(1), 6, 50, "2800.00", 8),
                flight("UK-606", "Bengaluru", "Kochi", d.plusDays(1), 11, 0, "3600.00", 4),
                flight("6E-707", "Mumbai", "Jaipur", d.plusDays(2), 16, 20, "4100.00", 0),
                flight("SG-808", "Chennai", "Kochi", d.plusDays(2), 8, 40, "2500.00", 5));
    }

    private static Flight flight(String no, String from, String to, LocalDate day, int h, int m, String price, int seats) {
        return new Flight(no, from, to, LocalDateTime.of(day, LocalTime.of(h, m)), new BigDecimal(price), seats);
    }

    @Override
    public void run(String... args) {
        for (Flight f : demoFlights()) {
            if (!flightRepository.existsByFlightNumberIgnoreCase(f.getFlightNumber())) {
                flightRepository.save(f);
            }
        }
    }
}
