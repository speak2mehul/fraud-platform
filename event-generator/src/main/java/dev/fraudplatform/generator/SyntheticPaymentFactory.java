package dev.fraudplatform.generator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

import dev.fraudplatform.common.Channel;
import dev.fraudplatform.common.FraudPattern;
import dev.fraudplatform.common.GroundTruthLabel;
import dev.fraudplatform.common.PaymentEvent;
import dev.fraudplatform.common.Rail;

/**
 * Produces one payment per call to {@link #next()}: mostly normal traffic, plus injected fraud
 * incidents. A multi-payment incident (a velocity burst, say) is planned up front and its payments
 * are spread over later ticks, interleaved with normal traffic, the way it would look on a real feed.
 *
 * <p>About {@code generator.fraud-rate} of all payments carry a fraud label. The start probability of
 * an incident is derived from that rate and the mean incident length.
 */
final class SyntheticPaymentFactory {

    /** A payment and its ground truth. Only the event goes to the decision path. */
    record GeneratedPayment(PaymentEvent event, GroundTruthLabel label) {
    }

    private record Planned(String accountId, BigDecimal amount, String beneficiaryId, Channel channel,
                           String ipCountry, FraudPattern pattern, String incidentId) {
    }

    private record Due(long tick, long seq, Planned payment) {
    }

    /** Payments per incident, inclusive range. */
    private static final Map<FraudPattern, int[]> INCIDENT_LENGTH = new EnumMap<>(Map.of(
            FraudPattern.VELOCITY_BURST, new int[] {6, 12},
            FraudPattern.NEW_BENEFICIARY_HIGH_AMOUNT, new int[] {1, 1},
            FraudPattern.FOREIGN_IP_DOMESTIC_ACCOUNT, new int[] {1, 3},
            FraudPattern.STRUCTURING, new int[] {3, 5},
            FraudPattern.DORMANT_REACTIVATION, new int[] {1, 3}));

    private static final List<FraudPattern> PATTERNS = List.copyOf(INCIDENT_LENGTH.keySet());

    /** Foreign IP countries. The same list serves genuine travel, so the country alone proves nothing. */
    private static final List<String> FOREIGN_COUNTRIES = List.of("AE", "GB", "US", "SG", "HK", "NG", "RU", "BR");

    private static final List<Channel> RETAIL_CHANNELS = List.of(Channel.MOBILE_APP, Channel.NET_BANKING, Channel.BRANCH);

    private final GeneratorProperties props;
    private final AccountPopulation population;
    private final Clock clock;
    private final Random rnd;
    private final double startProbability;
    private final PriorityQueue<Due> pending =
            new PriorityQueue<>(Comparator.comparingLong(Due::tick).thenComparingLong(Due::seq));

    private long tick;
    private long seq;
    private long incidents;

    SyntheticPaymentFactory(GeneratorProperties props, AccountPopulation population, Clock clock) {
        if (props.fraudRate() < 0 || props.fraudRate() >= 1) {
            throw new IllegalArgumentException("generator.fraud-rate must be in [0, 1)");
        }
        this.props = props;
        this.population = population;
        this.clock = clock;
        this.rnd = new Random(props.seed());
        double meanLength = INCIDENT_LENGTH.values().stream().mapToDouble(r -> (r[0] + r[1]) / 2.0).average().orElse(1);
        // Fraud payments per tick f = starts per free tick s * (1 - f) * meanLength, so s = f / ((1 - f) * L).
        this.startProbability = props.fraudRate() / ((1 - props.fraudRate()) * meanLength);
    }

    synchronized GeneratedPayment next() {
        tick++;
        Due head = pending.peek();
        if (head != null && head.tick() <= tick) {
            return emit(pending.poll().payment());
        }
        if (rnd.nextDouble() < startProbability) {
            planIncident(PATTERNS.get(rnd.nextInt(PATTERNS.size())));
            return emit(pending.poll().payment());
        }
        return emit(normalPayment());
    }

    double startProbability() {
        return startProbability;
    }

    // ---------------------------------------------------------------- normal traffic

    private Planned normalPayment() {
        SyntheticAccount a = population.randomActive(rnd);
        boolean knownBeneficiary = rnd.nextDouble() < 0.92;
        String beneficiary = knownBeneficiary ? pick(a.knownBeneficiaries()) : SyntheticIds.beneficiary(rnd);

        double factor = Math.exp(rnd.nextGaussian() * 0.6);
        if (knownBeneficiary && rnd.nextDouble() < 0.02) {
            factor = 3 + rnd.nextDouble() * 3;          // genuine large payment: noise the rules must tolerate
        }
        if (!knownBeneficiary) {
            factor = Math.min(factor, 1.0);             // genuine first payments to someone new are usually small
        }
        BigDecimal amount = rupees(a.medianAmount().doubleValue() * factor);

        Channel channel = rnd.nextDouble() < 0.85 ? a.preferredChannel() : otherChannel(a);
        boolean travelling = !a.domesticOnly() && rnd.nextDouble() < 0.02;
        String ip = travelling ? pick(FOREIGN_COUNTRIES) : a.homeCountry();

        return new Planned(a.accountId(), amount, beneficiary, channel, ip, FraudPattern.NONE, null);
    }

    // ---------------------------------------------------------------- fraud incidents

    private void planIncident(FraudPattern pattern) {
        String incidentId = "INC-%06d".formatted(++incidents);
        int[] range = INCIDENT_LENGTH.get(pattern);
        int n = range[0] + rnd.nextInt(range[1] - range[0] + 1);
        long at = tick;

        switch (pattern) {
            case VELOCITY_BURST -> {
                // Many small payments to new (mule) beneficiaries in a minute or two.
                SyntheticAccount a = population.randomActive(rnd);
                String beneficiary = SyntheticIds.beneficiary(rnd);
                for (int i = 0; i < n; i++) {
                    if (i > 0 && rnd.nextDouble() < 0.7) {
                        beneficiary = SyntheticIds.beneficiary(rnd);
                    }
                    BigDecimal amount = BigDecimal.valueOf(500 + rnd.nextInt(4_500));
                    schedule(at, new Planned(a.accountId(), amount, beneficiary, Channel.MOBILE_APP,
                            a.homeCountry(), pattern, incidentId));
                    at += 3 + rnd.nextInt(23);
                }
            }
            case NEW_BENEFICIARY_HIGH_AMOUNT -> {
                SyntheticAccount a = population.randomActive(rnd);
                double amount = Math.max(a.medianAmount().doubleValue() * (8 + rnd.nextDouble() * 17), 25_000);
                schedule(at, new Planned(a.accountId(), thousands(amount), SyntheticIds.beneficiary(rnd),
                        a.preferredChannel(), a.homeCountry(), pattern, incidentId));
            }
            case FOREIGN_IP_DOMESTIC_ACCOUNT -> {
                SyntheticAccount a = population.randomActiveDomesticOnly(rnd);
                String ip = pick(FOREIGN_COUNTRIES);
                for (int i = 0; i < n; i++) {
                    String beneficiary = rnd.nextDouble() < 0.7 ? SyntheticIds.beneficiary(rnd) : pick(a.knownBeneficiaries());
                    BigDecimal amount = rupees(a.medianAmount().doubleValue() * (1 + rnd.nextDouble() * 3));
                    Channel channel = rnd.nextBoolean() ? Channel.NET_BANKING : Channel.MOBILE_APP;
                    schedule(at, new Planned(a.accountId(), amount, beneficiary, channel, ip, pattern, incidentId));
                    at += 10 + rnd.nextInt(90);
                }
            }
            case STRUCTURING -> {
                // Round amounts just under the threshold, minutes apart, to one or two new beneficiaries.
                SyntheticAccount a = population.randomActive(rnd);
                String first = SyntheticIds.beneficiary(rnd);
                String second = rnd.nextBoolean() ? first : SyntheticIds.beneficiary(rnd);
                for (int i = 0; i < n; i++) {
                    BigDecimal amount = props.structuringThreshold()
                            .subtract(BigDecimal.valueOf(100L * (1 + rnd.nextInt(15))));
                    schedule(at, new Planned(a.accountId(), amount, i % 2 == 0 ? first : second,
                            a.preferredChannel(), a.homeCountry(), pattern, incidentId));
                    at += 50 + rnd.nextInt(550);
                }
            }
            case DORMANT_REACTIVATION -> {
                SyntheticAccount a = population.randomDormant(rnd);
                String beneficiary = SyntheticIds.beneficiary(rnd);
                Channel channel = rnd.nextBoolean() ? Channel.MOBILE_APP : Channel.NET_BANKING;
                for (int i = 0; i < n; i++) {
                    double amount = Math.max(a.medianAmount().doubleValue() * (5 + rnd.nextDouble() * 10), 20_000);
                    schedule(at, new Planned(a.accountId(), thousands(amount), beneficiary, channel,
                            a.homeCountry(), pattern, incidentId));
                    at += 5 + rnd.nextInt(45);
                }
            }
            case NONE -> throw new IllegalArgumentException("NONE is not a fraud pattern");
        }
    }

    // ---------------------------------------------------------------- helpers

    private void schedule(long atTick, Planned payment) {
        pending.add(new Due(atTick, seq++, payment));
    }

    private GeneratedPayment emit(Planned p) {
        Instant ts = clock.instant();
        String txnId = SyntheticIds.txn(rnd);
        BigDecimal amount = p.amount().setScale(2, RoundingMode.HALF_UP);   // always rupees and paise
        PaymentEvent event = new PaymentEvent(txnId, p.accountId(), railFor(amount), amount, "INR",
                p.beneficiaryId(), p.channel(), p.ipCountry(), ts);
        GroundTruthLabel label = new GroundTruthLabel(txnId, p.accountId(), p.pattern(), p.incidentId(), ts);
        return new GeneratedPayment(event, label);
    }

    /** Picks a rail that can carry the amount: UPI up to 1 lakh, IMPS up to 5 lakh, RTGS from 2 lakh, NEFT any. */
    private Rail railFor(BigDecimal amount) {
        double v = amount.doubleValue();
        double r = rnd.nextDouble();
        if (v >= 200_000) {
            return r < 0.6 ? Rail.RTGS : Rail.NEFT;
        }
        if (v > 100_000) {
            return r < 0.6 ? Rail.IMPS : Rail.NEFT;
        }
        return r < 0.55 ? Rail.UPI : r < 0.85 ? Rail.IMPS : Rail.NEFT;
    }

    private Channel otherChannel(SyntheticAccount a) {
        if ("SME".equals(a.segment())) {
            Channel[] all = Channel.values();
            return all[rnd.nextInt(all.length)];
        }
        return pick(RETAIL_CHANNELS);
    }

    private <T> T pick(List<T> items) {
        return items.get(rnd.nextInt(items.size()));
    }

    private static BigDecimal rupees(double amount) {
        return BigDecimal.valueOf(Math.max(amount, 10)).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal thousands(double amount) {
        return BigDecimal.valueOf(Math.round(amount / 1_000) * 1_000L).setScale(2, RoundingMode.UNNECESSARY);
    }
}
