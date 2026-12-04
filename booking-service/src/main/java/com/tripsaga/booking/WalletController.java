package com.tripsaga.booking;

import feign.FeignException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Supplier;

/**
 * The caller's demo wallet. payment-service owns the balance; this checks the token and passes on
 * the caller's own user id, so nobody can read or reset someone else's wallet through the gateway.
 */
@RestController
public class WalletController {

    private final PaymentClient paymentClient;
    private final AppUserRepository users;

    public WalletController(PaymentClient paymentClient, AppUserRepository users) {
        this.paymentClient = paymentClient;
        this.users = users;
    }

    /** No userId in the response: the caller already knows whose wallet it is. */
    public record WalletResponse(BigDecimal balance, List<WalletDto.Entry> entries) {
        static WalletResponse from(WalletDto w) {
            return new WalletResponse(w.balance(), w.entries() == null ? List.of() : w.entries());
        }
    }

    @GetMapping("/wallet")
    public WalletResponse mine(CurrentUser user) {
        return WalletResponse.from(call(() -> paymentClient.getWallet(user.id())));
    }

    /** ADMIN (enforced for /admin/**): put a user's balance back to the start amount for a demo. */
    @PostMapping("/admin/wallets/{username}/reset")
    public WalletResponse reset(@PathVariable String username) {
        AppUser target = users.findByUsername(username)
                .orElseThrow(() -> new NotFoundException("User " + username + " not found"));
        return WalletResponse.from(call(() -> paymentClient.resetWallet(target.getId())));
    }

    private static WalletDto call(Supplier<WalletDto> call) {
        try {
            WalletDto w = call.get();
            if (w == null) {
                throw new ServiceUnavailableException("payment-service returned no wallet");
            }
            return w;
        } catch (FeignException e) {
            throw new ServiceUnavailableException("payment-service is unavailable");
        }
    }
}
