package com.tripsaga.payment;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RefundController {

    private final RefundService refundService;

    public RefundController(RefundService refundService) {
        this.refundService = refundService;
    }

    /**
     * 201 for the request that performs the refund, 200 (same body) when the payment had already
     * been refunded. Both mean "this payment is refunded".
     */
    @PostMapping("/payments/{paymentId}/refunds")
    public ResponseEntity<RefundResponse> refund(@PathVariable Long paymentId) {
        RefundOutcome outcome = refundService.refund(paymentId);
        Refund refund = outcome.refund();
        RefundResponse body = new RefundResponse(
                refund.getId(), refund.getPaymentId(), refund.getStatus(), refund.getAmount());
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK).body(body);
    }
}
