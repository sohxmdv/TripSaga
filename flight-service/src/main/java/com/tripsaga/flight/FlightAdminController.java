package com.tripsaga.flight;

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
import java.time.LocalDateTime;
import java.util.List;

/**
 * Admin inventory management (ADMIN JWT, see AdminAuthInterceptor). No hard delete: deactivate
 * instead. Seat counts change only through compare-and-set, so a reservation made while the admin
 * was editing is never overwritten.
 */
@RestController
public class FlightAdminController {

    static final int MAX_SEATS = 1000;
    static final BigDecimal MAX_PRICE = new BigDecimal("1000000");

    private final FlightRepository flights;

    public FlightAdminController(FlightRepository flights) {
        this.flights = flights;
    }

    /** Details an admin can create or edit. availableSeats is used on create only. */
    public record FlightInput(String flightNumber, String origin, String destination, LocalDateTime departureTime,
                              BigDecimal price, Integer availableSeats) {
    }

    /** expectedAvailableSeats = the count the admin was looking at. */
    public record SeatsInput(Integer availableSeats, Integer expectedAvailableSeats) {
    }

    public record ActiveInput(Boolean active) {
    }

    @GetMapping("/admin/flights")
    public List<Flight> all() {
        return flights.search(null, null);
    }

    @PostMapping("/admin/flights")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Flight create(@RequestBody FlightInput in) {
        Valid v = validate(in);
        int seats = seats(in.availableSeats(), "availableSeats");
        if (flights.duplicateExists(v.number, in.departureTime(), null)) {
            throw new ConflictException("Flight " + v.number + " already departs at that time");
        }
        return flights.save(new Flight(v.number, v.origin, v.destination, in.departureTime(), in.price(), seats));
    }

    @PutMapping("/admin/flights/{id}")
    @Transactional
    public Flight update(@PathVariable Long id, @RequestBody FlightInput in) {
        Valid v = validate(in);
        find(id);
        if (flights.duplicateExists(v.number, in.departureTime(), id)) {
            throw new ConflictException("Flight " + v.number + " already departs at that time");
        }
        flights.updateDetails(id, v.number, v.origin, v.destination, in.departureTime(), in.price());
        return find(id);
    }

    @PutMapping("/admin/flights/{id}/seats")
    @Transactional
    public Flight setSeats(@PathVariable Long id, @RequestBody SeatsInput in) {
        if (in == null) {
            throw new BadRequestException("Request body is required");
        }
        int seats = seats(in.availableSeats(), "availableSeats");
        if (in.expectedAvailableSeats() == null) {
            throw new BadRequestException("expectedAvailableSeats is required (the count you were looking at)");
        }
        find(id);
        if (flights.setSeatsIf(id, in.expectedAvailableSeats(), seats) == 0) {
            int now = find(id).getAvailableSeats();
            throw new ConflictException("Seats changed to " + now + " while you were editing. Check and try again.");
        }
        return find(id);
    }

    @PutMapping("/admin/flights/{id}/active")
    @Transactional
    public Flight setActive(@PathVariable Long id, @RequestBody ActiveInput in) {
        if (in == null || in.active() == null) {
            throw new BadRequestException("active (true or false) is required");
        }
        find(id);
        flights.setActive(id, in.active());
        return find(id);
    }

    private Flight find(Long id) {
        return flights.findById(id).orElseThrow(() -> new NotFoundException("Flight " + id + " not found"));
    }

    private record Valid(String number, String origin, String destination) {
    }

    private static Valid validate(FlightInput in) {
        if (in == null) {
            throw new BadRequestException("Request body is required");
        }
        String number = text(in.flightNumber(), "flightNumber", 12).toUpperCase();
        if (!number.matches("[A-Z0-9]{2}-?[0-9]{1,4}")) {
            throw new BadRequestException("flightNumber must look like AI-101");
        }
        String origin = text(in.origin(), "origin", 60);
        String destination = text(in.destination(), "destination", 60);
        if (origin.equalsIgnoreCase(destination)) {
            throw new BadRequestException("origin and destination must differ");
        }
        if (in.departureTime() == null) {
            throw new BadRequestException("departureTime is required");
        }
        if (in.price() == null || in.price().signum() <= 0 || in.price().compareTo(MAX_PRICE) > 0
                || in.price().scale() > 2) {
            throw new BadRequestException("price must be between 0.01 and 1000000 with at most 2 decimals");
        }
        return new Valid(number, origin, destination);
    }

    private static String text(String s, String field, int max) {
        if (s == null || s.isBlank()) {
            throw new BadRequestException(field + " is required");
        }
        String t = s.trim();
        if (t.length() > max) {
            throw new BadRequestException(field + " is longer than " + max + " characters");
        }
        return t;
    }

    private static int seats(Integer n, String field) {
        if (n == null || n < 0 || n > MAX_SEATS) {
            throw new BadRequestException(field + " must be between 0 and " + MAX_SEATS);
        }
        return n;
    }
}
