package com.tripsaga.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "hotel_reservation")
public class HotelReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Plain column, deliberately not a @ManyToOne: keeps the entity simple. */
    @Column(name = "hotel_id", nullable = false)
    private Long hotelId;

    /** Belongs to booking-service's database. Just a number here, never a foreign key. */
    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    protected HotelReservation() {
        // required by JPA
    }

    public HotelReservation(Long hotelId, Long bookingId, ReservationStatus status) {
        this.hotelId = hotelId;
        this.bookingId = bookingId;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public Long getHotelId() {
        return hotelId;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public ReservationStatus getStatus() {
        return status;
    }
}
