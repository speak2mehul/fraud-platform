package dev.fraudplatform.common;

/** Ground-truth label for a payment. NONE means a normal payment. */
public enum FraudPattern {
    NONE,
    /** Many small payments to new beneficiaries within minutes. */
    VELOCITY_BURST,
    /** A first payment to a new beneficiary, far above the account's usual amount. */
    NEW_BENEFICIARY_HIGH_AMOUNT,
    /** A foreign IP on an account the customer keeps domestic-only. */
    FOREIGN_IP_DOMESTIC_ACCOUNT,
    /** Several round amounts placed just under a review threshold. */
    STRUCTURING,
    /** A long-dormant account suddenly sending large payments. */
    DORMANT_REACTIVATION;

    public boolean isFraud() {
        return this != NONE;
    }
}
