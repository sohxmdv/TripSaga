package com.tripsaga.hotel;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * Demo hotels, inserted by name and city: one that already exists is left alone, so an existing
 * database gets only the new ones and restarting never duplicates anything. The first three keep
 * their small room counts (3, 2, 1); Fort Kochi Homestay starts full. Mumbai has a hotel but no
 * flight goes there, to show the "different city" warning.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private final HotelRepository hotelRepository;

    public DataSeeder(HotelRepository hotelRepository) {
        this.hotelRepository = hotelRepository;
    }

    static List<Hotel> demoHotels() {
        return List.of(
                hotel("Sea Breeze Resort", "Goa", "3500.00", 3),
                hotel("Palm Grove Hotel", "Goa", "2800.00", 2),
                hotel("Sunset Beach Inn", "Goa", "4200.00", 1),
                hotel("Pink City Haveli", "Jaipur", "3800.00", 4),
                hotel("Amber Courtyard", "Jaipur", "2200.00", 2),
                hotel("Backwater Retreat", "Kochi", "4600.00", 3),
                hotel("Fort Kochi Homestay", "Kochi", "1900.00", 0),
                hotel("Marine Drive Suites", "Mumbai", "6500.00", 2));
    }

    private static Hotel hotel(String name, String city, String price, int rooms) {
        return new Hotel(name, city, new BigDecimal(price), rooms);
    }

    @Override
    public void run(String... args) {
        for (Hotel h : demoHotels()) {
            if (!hotelRepository.duplicateExists(h.getName(), h.getCity(), null)) {
                hotelRepository.save(h);
            }
        }
    }
}
