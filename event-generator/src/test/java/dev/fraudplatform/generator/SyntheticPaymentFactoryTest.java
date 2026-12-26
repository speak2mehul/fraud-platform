package dev.fraudplatform.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.fraudplatform.common.FraudPattern;
import dev.fraudplatform.common.PaymentEvent;
import dev.fraudplatform.common.Rail;
import dev.fraudplatform.generator.SyntheticPaymentFactory.GeneratedPayment;

class SyntheticPaymentFactoryTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-28T04:30:00Z"), ZoneOffset.UTC);
    static final GeneratorProperties PROPS =
            new GeneratorProperties(false, 200, 42, 500, 0.03, 0.05, 0.6, new BigDecimal("50000"), false);
    static final int N = 200_000;

    static AccountPopulation population;
    static List<GeneratedPayment> payments;

    @BeforeAll
    static void generate() {
        population = AccountPopulation.create(PROPS, CLOCK);
        payments = run(PROPS, N);
    }

    static List<GeneratedPayment> run(GeneratorProperties props, int n) {
        var factory = new SyntheticPaymentFactory(props, AccountPopulation.create(props, CLOCK), CLOCK);
        List<GeneratedPayment> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(factory.next());
        }
        return out;
    }

    @Test
    void fraudShareIsCloseToTheConfiguredRate() {
        double share = payments.stream().filter(p -> p.label().fraud()).count() / (double) N;
        assertThat(share).isBetween(0.025, 0.035);
    }

    @Test
    void everyPatternAppears() {
        Map<FraudPattern, Long> counts = payments.stream()
                .collect(Collectors.groupingBy(p -> p.label().pattern(), Collectors.counting()));
        assertThat(counts.keySet()).containsExactlyInAnyOrder(FraudPattern.values());
    }

    @Test
    void eventAndLabelDescribeTheSamePayment() {
        assertThat(payments).allSatisfy(p -> {
            assertThat(p.label().txnId()).isEqualTo(p.event().txnId());
            assertThat(p.label().accountId()).isEqualTo(p.event().accountId());
            assertThat(p.label().incidentId() == null).isEqualTo(!p.label().fraud());
        });
        assertThat(payments.stream().map(p -> p.event().txnId()).distinct().count()).isEqualTo(N);
    }

    @Test
    void railsRespectTheirLimits() {
        assertThat(payments).allSatisfy(p -> {
            PaymentEvent e = p.event();
            if (e.rail() == Rail.UPI) assertThat(e.amount()).isLessThanOrEqualTo(new BigDecimal("100000"));
            if (e.rail() == Rail.IMPS) assertThat(e.amount()).isLessThanOrEqualTo(new BigDecimal("500000"));
            if (e.rail() == Rail.RTGS) assertThat(e.amount()).isGreaterThanOrEqualTo(new BigDecimal("200000"));
            assertThat(e.amount()).isPositive();
            assertThat(e.currency()).isEqualTo("INR");
        });
    }

    @Test
    void domesticOnlyAccountsShowForeignIpsOnlyInThatFraudPattern() {
        Set<String> domesticOnly = population.all().stream()
                .filter(SyntheticAccount::domesticOnly).map(SyntheticAccount::accountId).collect(Collectors.toSet());
        assertThat(payments).filteredOn(p -> domesticOnly.contains(p.event().accountId()))
                .filteredOn(p -> !"IN".equals(p.event().ipCountry()))
                .isNotEmpty()
                .allSatisfy(p -> assertThat(p.label().pattern()).isEqualTo(FraudPattern.FOREIGN_IP_DOMESTIC_ACCOUNT));
    }

    @Test
    void dormantAccountsAppearOnlyWhenReactivatedByFraud() {
        Set<String> dormant = population.all().stream()
                .filter(SyntheticAccount::dormant).map(SyntheticAccount::accountId).collect(Collectors.toSet());
        assertThat(payments).filteredOn(p -> dormant.contains(p.event().accountId()))
                .isNotEmpty()
                .allSatisfy(p -> assertThat(p.label().pattern()).isEqualTo(FraudPattern.DORMANT_REACTIVATION));
    }

    @Test
    void structuringAmountsSitJustUnderTheThreshold() {
        BigDecimal threshold = PROPS.structuringThreshold();
        assertThat(payments).filteredOn(p -> p.label().pattern() == FraudPattern.STRUCTURING)
                .isNotEmpty()
                .allSatisfy(p -> assertThat(p.event().amount())
                        .isLessThan(threshold)
                        .isGreaterThanOrEqualTo(threshold.subtract(new BigDecimal("1500"))));
    }

    @Test
    void velocityBurstsHaveSeveralSmallPaymentsFromOneAccount() {
        Map<String, List<GeneratedPayment>> incidents = payments.stream()
                .filter(p -> p.label().pattern() == FraudPattern.VELOCITY_BURST)
                .collect(Collectors.groupingBy(p -> p.label().incidentId()));
        assertThat(incidents).isNotEmpty();
        // The last incident may be cut off at the end of the run; every finished one has 6 to 12 payments.
        long complete = incidents.values().stream().filter(l -> l.size() >= 6 && l.size() <= 12).count();
        assertThat(complete).isGreaterThanOrEqualTo(incidents.size() - 1L);
        assertThat(incidents.values()).allSatisfy(l -> {
            assertThat(l.stream().map(p -> p.event().accountId()).distinct()).hasSize(1);
            assertThat(l).allSatisfy(p -> assertThat(p.event().amount()).isLessThan(new BigDecimal("5000")));
        });
    }

    @Test
    void sameSeedGivesTheSameSequence() {
        List<GeneratedPayment> again = run(PROPS, 5_000);
        assertThat(again).isEqualTo(payments.subList(0, 5_000));
    }
}
