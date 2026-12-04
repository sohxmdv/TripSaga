package com.tripsaga.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A demo wallet, one per user. The user id comes from booking-service (which owns users); here it
 * is just a number. The balance only changes through the conditional updates in WalletRepository,
 * so it can never go below zero.
 */
@Entity
@Table(name = "wallet")
public class Wallet implements Persistable<Long> {

    /** A new Wallet is always INSERTed (never merged), so a creation race fails instead of overwriting. */
    @Transient
    private boolean isNew = true;

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal balance;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Wallet() {
        // required by JPA
    }

    Wallet(Long userId, BigDecimal balance) {
        this.userId = userId;
        this.balance = balance;
        this.updatedAt = LocalDateTime.now();
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public Long getId() { return userId; }

    @Override
    public boolean isNew() { return isNew; }

    /** When an admin last put the balance back to the start amount (not a ledger movement). */
    @Column(name = "last_reset_at")
    private LocalDateTime lastResetAt;

    public LocalDateTime getLastResetAt() { return lastResetAt; }

    public Long getUserId() { return userId; }
    public BigDecimal getBalance() { return balance; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
