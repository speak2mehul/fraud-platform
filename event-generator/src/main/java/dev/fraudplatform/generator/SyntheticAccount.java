package dev.fraudplatform.generator;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import dev.fraudplatform.common.Channel;

/**
 * One synthetic customer account. {@code medianAmount} and {@code preferredChannel} shape the
 * generator's behaviour only; they are not written to Postgres, so the rules scorer has to learn
 * "usual" amounts from the payment history, as a real system would.
 */
record SyntheticAccount(
        String accountId,
        String segment,
        String homeCountry,
        boolean domesticOnly,
        boolean dormant,
        LocalDate openedOn,
        Instant lastActiveAt,
        BigDecimal medianAmount,
        Channel preferredChannel,
        List<String> knownBeneficiaries) {

    String status() {
        return dormant ? "DORMANT" : "ACTIVE";
    }
}
