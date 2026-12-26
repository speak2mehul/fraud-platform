package dev.fraudplatform.common;

import java.time.Instant;

/**
 * The true label of one payment, published to {@link Topics#GROUND_TRUTH} for evaluation only.
 *
 * @param incidentId groups the payments of one injected fraud incident (null for normal payments),
 *                   so evals can measure recall per incident as well as per payment
 */
public record GroundTruthLabel(
        String txnId,
        String accountId,
        FraudPattern pattern,
        String incidentId,
        Instant ts) {

    public boolean fraud() {
        return pattern.isFraud();
    }
}
