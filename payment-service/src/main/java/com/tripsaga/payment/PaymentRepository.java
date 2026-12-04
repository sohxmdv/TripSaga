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
    @Query("UPDATE Payment p SET p.status = :newStatus "
            + "WHERE p.id = :id AND p.status = :expectedStatus")
    int transitionStatus(@Param("id") Long id,
                         @Param("expectedStatus") PaymentStatus expectedStatus,
                         @Param("newStatus") PaymentStatus newStatus);

    /**
     * SUCCESS -> REFUNDED. Returns 1 only for the first caller; any repeated or simultaneous call
     * returns 0. That is what makes a refund happen at most once.
     */
    default int markRefunded(Long id) {
        return transitionStatus(id, PaymentStatus.SUCCESS, PaymentStatus.REFUNDED);
    }
}
