package com.tripsaga.booking;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "payment-service", url = "${tripsaga.services.payment-url:}")
public interface PaymentClient {

    /** HTTP 200 for both outcomes: look at status in the body (SUCCESS or FAILED). */
    @PostMapping("/payments")
    PaymentResponse pay(@RequestBody PaymentRequest request);

    /** 201 the first time, 200 when already refunded. */
    @PostMapping("/payments/{paymentId}/refunds")
    RefundResponse refund(@PathVariable("paymentId") Long paymentId);

    /** The user's demo wallet; payment-service creates it with the start balance on first use. */
    @GetMapping("/wallets/{userId}")
    WalletDto getWallet(@PathVariable("userId") Long userId);

    @PostMapping("/wallets/{userId}/reset")
    WalletDto resetWallet(@PathVariable("userId") Long userId);
}
