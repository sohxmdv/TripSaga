package com.tripsaga.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /**
     * Conditional status change in ONE SQL statement: only a row that currently has the
     * expected status is changed.
     *
     * @return 1 if the row changed, 0 if it does not exist or was not in the expected status
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Payment p SET p.status = :newStatus, p.updatedAt = :now "
            + "WHERE p.id = :id AND p.status = :expectedStatus")
    int transitionStatus(@Param("id") Long id,
                         @Param("expectedStatus") PaymentStatus expectedStatus,
                         @Param("newStatus") PaymentStatus newStatus,
                         @Param("now") java.time.LocalDateTime now);

    /**
     * SUCCESS -> REFUNDED. Returns 1 only for the first caller; any repeated or simultaneous call
     * returns 0. That is what makes a refund happen at most once.
     */
    default int markRefunded(Long id) {
        return transitionStatus(id, PaymentStatus.SUCCESS, PaymentStatus.REFUNDED, java.time.LocalDateTime.now());
    }

    /** The one successful charge of a booking (SUCCESS, or REFUNDED later), if any. */
    java.util.Optional<Payment> findByChargedBookingId(Long bookingId);

    java.util.List<Payment> findTop200ByUserIdOrderByIdDesc(Long userId);

    /** Admin search; every filter is optional (null = any). Dates compare created_at. */
    @Query("SELECT p FROM Payment p WHERE (:status IS NULL OR p.status = :status) "
            + "AND (:method IS NULL OR p.method = :method) "
            + "AND (:username IS NULL OR LOWER(p.username) = LOWER(:username)) "
            + "AND (:bookingId IS NULL OR p.bookingId = :bookingId) "
            + "AND (:from IS NULL OR p.createdAt >= :from) "
            + "AND (:to IS NULL OR p.createdAt < :to) ORDER BY p.id DESC")
    java.util.List<Payment> search(@Param("status") PaymentStatus status, @Param("method") PaymentMethod method,
                                   @Param("username") String username, @Param("bookingId") Long bookingId,
                                   @Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to);

    // ----- one-off fill-in for rows written before these columns existed (see PaymentBackfill) -----

    java.util.List<Payment> findByReferenceIsNull();

    @Modifying
    @Query("UPDATE Payment p SET p.reference = :reference WHERE p.id = :id AND p.reference IS NULL")
    int setReference(@Param("id") Long id, @Param("reference") String reference);

    @Modifying
    @Query("UPDATE Payment p SET p.method = com.tripsaga.payment.PaymentMethod.CARD WHERE p.method IS NULL")
    int fillMethod();
}
