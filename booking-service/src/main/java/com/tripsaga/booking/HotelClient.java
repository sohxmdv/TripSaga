package com.tripsaga.booking;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "hotel-service", url = "${tripsaga.services.hotel-url:}")
public interface HotelClient {

    @GetMapping("/hotels/{id}")
    HotelDto getHotel(@PathVariable("id") Long id);

    @PostMapping("/hotels/{id}/reservations")
    ReservationResponse reserve(@PathVariable("id") Long id, @RequestBody ReserveRequest request);

    @PostMapping("/hotel-reservations/{reservationId}/release")
    ReservationResponse release(@PathVariable("reservationId") Long reservationId);
}
