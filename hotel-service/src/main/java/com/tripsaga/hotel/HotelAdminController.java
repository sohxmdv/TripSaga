package com.tripsaga.hotel;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/**
 * Admin inventory management (ADMIN JWT, see AdminAuthInterceptor). No hard delete: deactivate
 * instead. Room counts change only through compare-and-set, so a reservation made while the admin
 * was editing is never overwritten.
 */
@RestController
public class HotelAdminController {

    static final int MAX_ROOMS = 1000;
    static final BigDecimal MAX_PRICE = new BigDecimal("1000000");

    private final HotelRepository hotels;

    public HotelAdminController(HotelRepository hotels) {
        this.hotels = hotels;
    }

    /** availableRooms is used on create only. */
    public record HotelInput(String name, String city, BigDecimal pricePerNight, Integer availableRooms) {
    }

    public record RoomsInput(Integer availableRooms, Integer expectedAvailableRooms) {
    }

    public record ActiveInput(Boolean active) {
    }

    @GetMapping("/admin/hotels")
    public List<Hotel> all() {
        return hotels.search(null);
    }

    @PostMapping("/admin/hotels")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Hotel create(@RequestBody HotelInput in) {
        validate(in);
        int rooms = rooms(in.availableRooms(), "availableRooms");
        String name = in.name().trim();
        String city = in.city().trim();
        if (hotels.duplicateExists(name, city, null)) {
            throw new ConflictException(name + " in " + city + " already exists");
        }
        return hotels.save(new Hotel(name, city, in.pricePerNight(), rooms));
    }

    @PutMapping("/admin/hotels/{id}")
    @Transactional
    public Hotel update(@PathVariable Long id, @RequestBody HotelInput in) {
        validate(in);
        find(id);
        String name = in.name().trim();
        String city = in.city().trim();
        if (hotels.duplicateExists(name, city, id)) {
            throw new ConflictException(name + " in " + city + " already exists");
        }
        hotels.updateDetails(id, name, city, in.pricePerNight());
        return find(id);
    }

    @PutMapping("/admin/hotels/{id}/rooms")
    @Transactional
    public Hotel setRooms(@PathVariable Long id, @RequestBody RoomsInput in) {
        if (in == null) {
            throw new BadRequestException("Request body is required");
        }
        int rooms = rooms(in.availableRooms(), "availableRooms");
        if (in.expectedAvailableRooms() == null) {
            throw new BadRequestException("expectedAvailableRooms is required (the count you were looking at)");
        }
        find(id);
        if (hotels.setRoomsIf(id, in.expectedAvailableRooms(), rooms) == 0) {
            int now = find(id).getAvailableRooms();
            throw new ConflictException("Rooms changed to " + now + " while you were editing. Check and try again.");
        }
        return find(id);
    }

    @PutMapping("/admin/hotels/{id}/active")
    @Transactional
    public Hotel setActive(@PathVariable Long id, @RequestBody ActiveInput in) {
        if (in == null || in.active() == null) {
            throw new BadRequestException("active (true or false) is required");
        }
        find(id);
        hotels.setActive(id, in.active());
        return find(id);
    }

    private Hotel find(Long id) {
        return hotels.findById(id).orElseThrow(() -> new NotFoundException("Hotel " + id + " not found"));
    }

    private static void validate(HotelInput in) {
        if (in == null) {
            throw new BadRequestException("Request body is required");
        }
        text(in.name(), "name", 100);
        text(in.city(), "city", 60);
        BigDecimal p = in.pricePerNight();
        if (p == null || p.signum() <= 0 || p.compareTo(MAX_PRICE) > 0 || p.scale() > 2) {
            throw new BadRequestException("pricePerNight must be between 0.01 and 1000000 with at most 2 decimals");
        }
    }

    private static void text(String s, String field, int max) {
        if (s == null || s.isBlank()) {
            throw new BadRequestException(field + " is required");
        }
        if (s.trim().length() > max) {
            throw new BadRequestException(field + " is longer than " + max + " characters");
        }
    }

    private static int rooms(Integer n, String field) {
        if (n == null || n < 0 || n > MAX_ROOMS) {
            throw new BadRequestException(field + " must be between 0 and " + MAX_ROOMS);
        }
        return n;
    }
}
