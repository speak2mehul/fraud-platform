package dev.fraudplatform.common;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A payment instruction as the fraud platform sees it on {@link Topics#PAYMENTS_RAW}.
 * It carries no label: services in the decision path must never learn the ground truth.
 */
public record PaymentEvent(
        String txnId,
        String accountId,
        Rail rail,
        BigDecimal amount,
        String currency,
        String beneficiaryId,
        Channel channel,
        String ipCountry,
        Instant ts) {
}
