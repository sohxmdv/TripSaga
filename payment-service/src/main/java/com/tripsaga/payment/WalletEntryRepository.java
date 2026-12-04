package com.tripsaga.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WalletEntryRepository extends JpaRepository<WalletEntry, Long> {

    List<WalletEntry> findTop10ByUserIdOrderByIdDesc(Long userId);

    java.util.List<WalletEntry> findTop200ByUserIdOrderByIdDesc(Long userId);

    List<WalletEntry> findByPaymentId(Long paymentId);
}
