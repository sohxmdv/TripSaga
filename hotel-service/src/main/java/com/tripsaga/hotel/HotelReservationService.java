package com.tripsaga.hotel;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HotelReservationService {

    private final HotelRepository hotelRepository;
    private final HotelReservationRepository reservationRepository;

    public HotelReservationService(HotelRepository hotelRepository,
                                   HotelReservationRepository reservationRepository) {
        this.hotelRepository = hotelRepository;
        this.reservationRepository = reservationRepository;
    }

    /**
     * Takes one room and records the reservation. Both happen in one transaction:
     * if saving the reservation fails, the room decrement is rolled back too.
     */
    @Transactional
    public HotelReservation reserve(Long hotelId, Long bookingId) {
        if (bookingId == null) {
            throw new BadRequestException("bookingId is required");
        }
        if (!hotelRepository.existsById(hotelId)) {
            throw new NotFoundException("Hotel " + hotelId + " not found");
        }
        if (hotelRepository.reserveRoom(hotelId) == 0) {
            boolean active = hotelRepository.findById(hotelId).map(Hotel::isActive).orElse(false);
            throw new NoRoomsException(active
                    ? "No rooms available on hotel " + hotelId
                    : "Hotel " + hotelId + " is not available for booking");
        }
        return reservationRepository.save(
                new HotelReservation(hotelId, bookingId, ReservationStatus.RESERVED));
    }

    /**
     * Compensation. Idempotent: releasing an already-released reservation succeeds
     * without putting a second room back.
     */
    @Transactional
    public void release(Long reservationId) {
        HotelReservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new NotFoundException("Reservation " + reservationId + " not found"));
        Long hotelId = reservation.getHotelId();

        // 1 only the first time; 0 means it was already released, which still counts as success.
        if (reservationRepository.markReleased(reservationId) == 1) {
            hotelRepository.releaseRoom(hotelId);
        }
    }
}
