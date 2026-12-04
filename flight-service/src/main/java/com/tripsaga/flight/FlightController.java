package com.tripsaga.flight;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class FlightController {

    private final FlightRepository flightRepository;
    private final FlightReservationService reservationService;

    public FlightController(FlightRepository flightRepository,
                            FlightReservationService reservationService) {
        this.flightRepository = flightRepository;
        this.reservationService = reservationService;
    }

    /**
     * All flights, including inactive ones (marked active=false) so old bookings still show their
     * flight. Optional filters: ?origin=&destination= (case-insensitive).
     */
    @GetMapping("/flights")
    public List<Flight> listFlights(@RequestParam(required = false) String origin,
                                    @RequestParam(required = false) String destination) {
        return flightRepository.search(blankToNull(origin), blankToNull(destination));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @GetMapping("/flights/{id}")
    public Flight getFlight(@PathVariable Long id) {
        return flightRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Flight " + id + " not found"));
    }

    @PostMapping("/flights/{id}/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse reserve(@PathVariable Long id, @RequestBody ReserveRequest request) {
        FlightReservation reservation = reservationService.reserve(id, request.bookingId());
        return new ReservationResponse(reservation.getId(), reservation.getStatus());
    }

    @PostMapping("/flight-reservations/{reservationId}/release")
    public ReservationResponse release(@PathVariable Long reservationId) {
        reservationService.release(reservationId);
        return new ReservationResponse(reservationId, ReservationStatus.RELEASED);
    }
}
