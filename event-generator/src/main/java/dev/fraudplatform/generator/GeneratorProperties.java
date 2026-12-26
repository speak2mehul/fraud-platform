package dev.fraudplatform.generator;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code generator.*} in application.yml.
 *
 * @param enabled              publish events on a schedule (false in unit tests)
 * @param intervalMs           one event per interval; 200 ms is about 5 events a second
 * @param seed                 same seed, same accounts and same event sequence
 * @param accounts             size of the synthetic account population
 * @param fraudRate            target share of payments that belong to an injected fraud pattern
 * @param dormantShare         share of accounts that are dormant (they only appear in reactivation fraud)
 * @param domesticOnlyShare    share of accounts the customer keeps domestic-only
 * @param structuringThreshold structuring amounts are placed just under this amount (INR)
 * @param seedAccounts         write the account population to ref.accounts in Postgres at startup
 */
@ConfigurationProperties("generator")
public record GeneratorProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("200") long intervalMs,
        @DefaultValue("42") long seed,
        @DefaultValue("500") int accounts,
        @DefaultValue("0.03") double fraudRate,
        @DefaultValue("0.05") double dormantShare,
        @DefaultValue("0.6") double domesticOnlyShare,
        @DefaultValue("50000") BigDecimal structuringThreshold,
        @DefaultValue("true") boolean seedAccounts) {
}
