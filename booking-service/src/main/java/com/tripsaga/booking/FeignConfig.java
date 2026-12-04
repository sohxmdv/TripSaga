package com.tripsaga.booking;

import feign.Retryer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feign must never retry on its own: reserve and pay are not idempotent, so a silent retry could
 * reserve two seats or charge twice. Retries of release/refund are done explicitly in
 * {@link CompensationRunner}. (NEVER_RETRY is also Spring Cloud's default; it is declared here so
 * the decision is visible.)
 */
@Configuration
public class FeignConfig {

    @Bean
    public Retryer feignRetryer() {
        return Retryer.NEVER_RETRY;
    }
}
