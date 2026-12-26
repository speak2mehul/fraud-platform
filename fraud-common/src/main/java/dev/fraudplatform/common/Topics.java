package dev.fraudplatform.common;

/** Kafka topic names, in one place. Topics are created by infra/kafka/create-topics.sh. */
public final class Topics {

    /** Payment events, keyed by accountId so each account's payments stay in order. */
    public static final String PAYMENTS_RAW = "payments.raw";

    /** Ground-truth labels, keyed by txnId. Read only by evaluation jobs, never by the decision path. */
    public static final String GROUND_TRUTH = "payments.labels";

    private Topics() {
    }
}
