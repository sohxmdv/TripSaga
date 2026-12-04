package com.tripsaga.flight;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface FlightRepository extends JpaRepository<Flight, Long> {

    /**
     * Atomic reserve: the "is there a seat?" check and the decrement are ONE SQL statement,
     * so two simultaneous bookings can never both take the last seat.
     *
     * The flight must also be active: an admin deactivating it races safely with bookings.
     *
     * @return 1 if a seat was taken, 0 if the flight is sold out, inactive or does not exist
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.availableSeats = f.availableSeats - 1 "
            + "WHERE f.id = :id AND f.availableSeats > 0 AND f.active = true")
    int reserveSeat(@Param("id") Long id);

    /** Puts one seat back into inventory (the compensation side of reserveSeat). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.availableSeats = f.availableSeats + 1 WHERE f.id = :id")
    int releaseSeat(@Param("id") Long id);

    /** Optional filters, case-insensitive exact match; null = any. */
    @Query("SELECT f FROM Flight f WHERE (:origin IS NULL OR LOWER(f.origin) = LOWER(:origin)) "
            + "AND (:destination IS NULL OR LOWER(f.destination) = LOWER(:destination)) ORDER BY f.id")
    List<Flight> search(@Param("origin") String origin, @Param("destination") String destination);

    boolean existsByFlightNumberIgnoreCase(String flightNumber);

    @Query("SELECT COUNT(f) > 0 FROM Flight f WHERE LOWER(f.flightNumber) = LOWER(:number) "
            + "AND f.departureTime = :departure AND (:exceptId IS NULL OR f.id <> :exceptId)")
    boolean duplicateExists(@Param("number") String number, @Param("departure") LocalDateTime departure,
                            @Param("exceptId") Long exceptId);

    /**
     * Admin seat count as compare-and-set: only applies if the count is still what the admin saw.
     * A reservation that slipped in between makes this return 0 instead of being overwritten.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.availableSeats = :seats WHERE f.id = :id AND f.availableSeats = :expected")
    int setSeatsIf(@Param("id") Long id, @Param("expected") int expected, @Param("seats") int seats);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.active = :active WHERE f.id = :id")
    int setActive(@Param("id") Long id, @Param("active") boolean active);

    /** Edits the details only. The seat counter is never written here, so it cannot be lost. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Flight f SET f.flightNumber = :number, f.origin = :origin, f.destination = :destination, "
            + "f.departureTime = :departure, f.price = :price WHERE f.id = :id")
    int updateDetails(@Param("id") Long id, @Param("number") String number, @Param("origin") String origin,
                      @Param("destination") String destination, @Param("departure") LocalDateTime departure,
                      @Param("price") BigDecimal price);
}
