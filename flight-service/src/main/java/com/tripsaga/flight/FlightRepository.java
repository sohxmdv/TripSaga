package com.tripsaga.flight;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FlightRepository extends JpaRepository<Flight, Long> {

    /**
     * Atomic reserve: the "is there a seat?" check and the decrement are ONE SQL statement,
     * so two simultaneous bookings can never both take the last seat.
     *
     * @return 1 if a seat was taken, 0 if the flight is sold out (or does not exist)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.availableSeats = f.availableSeats - 1 "
            + "WHERE f.id = :id AND f.availableSeats > 0")
    int reserveSeat(@Param("id") Long id);

    /** Puts one seat back into inventory (the compensation side of reserveSeat). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.availableSeats = f.availableSeats + 1 WHERE f.id = :id")
    int releaseSeat(@Param("id") Long id);
}
