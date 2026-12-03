package com.tripsaga.flight;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "flight_reservation")
public class FlightReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Plain column, deliberately not a @ManyToOne: keeps the entity simple. */
    @Column(name = "flight_id", nullable = false)
    private Long flightId;

    /** Belongs to booking-service's database. Just a number here, never a foreign key. */
    @Column(name = "booking_id", nullable = false)
    private Long bookingId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    protected FlightReservation() {
        // required by JPA
    }

    public FlightReservation(Long flightId, Long bookingId, ReservationStatus status) {
        this.flightId = flightId;
        this.bookingId = bookingId;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public Long getFlightId() {
        return flightId;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public ReservationStatus getStatus() {
        return status;
    }
}
