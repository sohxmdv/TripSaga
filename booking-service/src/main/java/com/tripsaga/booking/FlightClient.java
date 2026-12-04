package com.tripsaga.booking;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "flight-service", url = "${tripsaga.services.flight-url:}")
public interface FlightClient {

    @GetMapping("/flights/{id}")
    FlightDto getFlight(@PathVariable("id") Long id);

    @PostMapping("/flights/{id}/reservations")
    ReservationResponse reserve(@PathVariable("id") Long id, @RequestBody ReserveRequest request);

    @PostMapping("/flight-reservations/{reservationId}/release")
    ReservationResponse release(@PathVariable("reservationId") Long reservationId);
}
