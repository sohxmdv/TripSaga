package com.tripsaga.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    /**
     * Check and debit in ONE SQL statement: only changes the row if the balance covers the amount.
     * Two simultaneous debits cannot both pass the check, so the balance never goes negative.
     *
     * @return 1 if debited, 0 if the balance was too low (or there is no wallet)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Wallet w SET w.balance = w.balance - :amount, w.updatedAt = :now "
            + "WHERE w.userId = :userId AND w.balance >= :amount")
    int debit(@Param("userId") Long userId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Wallet w SET w.balance = w.balance + :amount, w.updatedAt = :now WHERE w.userId = :userId")
    int credit(@Param("userId") Long userId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Wallet w SET w.balance = :amount, w.updatedAt = :now WHERE w.userId = :userId")
    int setBalance(@Param("userId") Long userId, @Param("amount") BigDecimal amount, @Param("now") LocalDateTime now);

    @Query("SELECT w.balance FROM Wallet w WHERE w.userId = :userId")
    BigDecimal balanceOf(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Wallet w SET w.lastResetAt = :now WHERE w.userId = :userId")
    int markReset(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
