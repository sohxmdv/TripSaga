package com.tripsaga.payment;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * Always HTTP 200 when the request was understood, whether the payment succeeded or was
     * declined. The outcome is in the "status" field of the body.
     */
    @PostMapping("/payments")
    public PaymentResponse pay(@RequestBody PaymentRequest request) {
        Payment payment = paymentService.process(request);
        return new PaymentResponse(payment.getId(), payment.getStatus(), payment.getFailureReason());
    }
}
