package com.tripsaga.flight;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FlightReservationService {

    private final FlightRepository flightRepository;
    private final FlightReservationRepository reservationRepository;

    public FlightReservationService(FlightRepository flightRepository,
                                    FlightReservationRepository reservationRepository) {
        this.flightRepository = flightRepository;
        this.reservationRepository = reservationRepository;
    }

    /**
     * Takes one seat and records the reservation. Both happen in one transaction:
     * if saving the reservation fails, the seat decrement is rolled back too.
     */
    @Transactional
    public FlightReservation reserve(Long flightId, Long bookingId) {
        if (bookingId == null) {
            throw new BadRequestException("bookingId is required");
        }
        if (!flightRepository.existsById(flightId)) {
            throw new NotFoundException("Flight " + flightId + " not found");
        }
        if (flightRepository.reserveSeat(flightId) == 0) {
            boolean active = flightRepository.findById(flightId).map(Flight::isActive).orElse(false);
            throw new NoSeatsException(active
                    ? "No seats available on flight " + flightId
                    : "Flight " + flightId + " is not available for booking");
        }
        return reservationRepository.save(
                new FlightReservation(flightId, bookingId, ReservationStatus.RESERVED));
    }

    /**
     * Compensation. Idempotent: releasing an already-released reservation succeeds
     * without putting a second seat back. Works for inactive flights too.
     */
    @Transactional
    public void release(Long reservationId) {
        FlightReservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new NotFoundException("Reservation " + reservationId + " not found"));
        Long flightId = reservation.getFlightId();

        // 1 only the first time; 0 means it was already released, which still counts as success.
        if (reservationRepository.markReleased(reservationId) == 1) {
            flightRepository.releaseSeat(flightId);
        }
    }
}
