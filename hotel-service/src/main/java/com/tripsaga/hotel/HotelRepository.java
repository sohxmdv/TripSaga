package com.tripsaga.hotel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HotelRepository extends JpaRepository<Hotel, Long> {

    /**
     * Atomic reserve: the "is there a room?" check and the decrement are ONE SQL statement,
     * so two simultaneous bookings can never both take the last room.
     *
     * @return 1 if a room was taken, 0 if the hotel is sold out (or does not exist)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.availableRooms = h.availableRooms - 1 "
            + "WHERE h.id = :id AND h.availableRooms > 0")
    int reserveRoom(@Param("id") Long id);

    /** Puts one room back into inventory (the compensation side of reserveRoom). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.availableRooms = h.availableRooms + 1 WHERE h.id = :id")
    int releaseRoom(@Param("id") Long id);
}
