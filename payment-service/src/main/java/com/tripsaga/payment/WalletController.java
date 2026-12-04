package com.tripsaga.payment;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal only: the gateway has no route to these. booking-service calls them with the id of the
 * logged-in user, after checking the token itself.
 */
@RestController
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/wallets/{userId}")
    public WalletService.WalletView get(@PathVariable Long userId) {
        if (userId <= 0) {
            throw new BadRequestException("userId must be positive");
        }
        return walletService.view(userId);
    }

    @PostMapping("/wallets/{userId}/reset")
    public WalletService.WalletView reset(@PathVariable Long userId) {
        if (userId <= 0) {
            throw new BadRequestException("userId must be positive");
        }
        return walletService.reset(userId);
    }
}
