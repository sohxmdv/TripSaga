package com.tripsaga.hotel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface HotelRepository extends JpaRepository<Hotel, Long> {

    /**
     * Atomic reserve: the "is there a room?" check and the decrement are ONE SQL statement,
     * so two simultaneous bookings can never both take the last room.
     *
     * @return 1 if a room was taken, 0 if the hotel is sold out (or does not exist)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.availableRooms = h.availableRooms - 1 "
            + "WHERE h.id = :id AND h.availableRooms > 0 AND h.active = true")
    int reserveRoom(@Param("id") Long id);

    /** Puts one room back into inventory (the compensation side of reserveRoom). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.availableRooms = h.availableRooms + 1 WHERE h.id = :id")
    int releaseRoom(@Param("id") Long id);

    /** Optional city filter, case-insensitive exact match; null = any. */
    @Query("SELECT h FROM Hotel h WHERE (:city IS NULL OR LOWER(h.city) = LOWER(:city)) ORDER BY h.id")
    List<Hotel> search(@Param("city") String city);

    @Query("SELECT COUNT(h) > 0 FROM Hotel h WHERE LOWER(h.name) = LOWER(:name) AND LOWER(h.city) = LOWER(:city) "
            + "AND (:exceptId IS NULL OR h.id <> :exceptId)")
    boolean duplicateExists(@Param("name") String name, @Param("city") String city, @Param("exceptId") Long exceptId);

    /** Admin room count as compare-and-set: 0 if a reservation changed it since the admin looked. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.availableRooms = :rooms WHERE h.id = :id AND h.availableRooms = :expected")
    int setRoomsIf(@Param("id") Long id, @Param("expected") int expected, @Param("rooms") int rooms);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.active = :active WHERE h.id = :id")
    int setActive(@Param("id") Long id, @Param("active") boolean active);

    /** Edits the details only. The room counter is never written here, so it cannot be lost. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Hotel h SET h.name = :name, h.city = :city, h.pricePerNight = :price WHERE h.id = :id")
    int updateDetails(@Param("id") Long id, @Param("name") String name, @Param("city") String city,
                      @Param("price") BigDecimal price);
}
