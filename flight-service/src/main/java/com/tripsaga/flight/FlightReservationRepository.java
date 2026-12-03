package com.tripsaga.flight;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FlightReservationRepository extends JpaRepository<FlightReservation, Long> {

    /**
     * Conditional status change in ONE SQL statement: only a row that currently has the
     * expected status is changed.
     *
     * @return 1 if the row changed, 0 if it was not in the expected status
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE FlightReservation r SET r.status = :newStatus "
            + "WHERE r.id = :id AND r.status = :expectedStatus")
    int transitionStatus(@Param("id") Long id,
                         @Param("expectedStatus") ReservationStatus expectedStatus,
                         @Param("newStatus") ReservationStatus newStatus);

    /**
     * RESERVED -> RELEASED. Returns 1 only the first time; any repeated call returns 0.
     * That is what makes release idempotent: the seat counter is only incremented
     * when this returns 1.
     */
    default int markReleased(Long id) {
        return transitionStatus(id, ReservationStatus.RESERVED, ReservationStatus.RELEASED);
    }
}
