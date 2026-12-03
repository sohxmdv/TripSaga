package com.tripsaga.hotel;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class HotelController {

    private final HotelRepository hotelRepository;
    private final HotelReservationService reservationService;

    public HotelController(HotelRepository hotelRepository,
                           HotelReservationService reservationService) {
        this.hotelRepository = hotelRepository;
        this.reservationService = reservationService;
    }

    @GetMapping("/hotels")
    public List<Hotel> listHotels() {
        return hotelRepository.findAll();
    }

    @GetMapping("/hotels/{id}")
    public Hotel getHotel(@PathVariable Long id) {
        return hotelRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Hotel " + id + " not found"));
    }

    @PostMapping("/hotels/{id}/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse reserve(@PathVariable Long id, @RequestBody ReserveRequest request) {
        HotelReservation reservation = reservationService.reserve(id, request.bookingId());
        return new ReservationResponse(reservation.getId(), reservation.getStatus());
    }

    @PostMapping("/hotel-reservations/{reservationId}/release")
    public ReservationResponse release(@PathVariable Long reservationId) {
        reservationService.release(reservationId);
        return new ReservationResponse(reservationId, ReservationStatus.RELEASED);
    }
}
