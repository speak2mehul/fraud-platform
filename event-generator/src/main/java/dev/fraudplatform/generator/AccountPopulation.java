package dev.fraudplatform.generator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import dev.fraudplatform.common.Channel;

/** The fixed set of synthetic accounts, built once from the seed. */
final class AccountPopulation {

    private final List<SyntheticAccount> all;
    private final List<SyntheticAccount> active;
    private final List<SyntheticAccount> activeDomesticOnly;
    private final List<SyntheticAccount> dormant;

    private AccountPopulation(List<SyntheticAccount> all) {
        this.all = List.copyOf(all);
        this.active = all.stream().filter(a -> !a.dormant()).toList();
        this.activeDomesticOnly = active.stream().filter(SyntheticAccount::domesticOnly).toList();
        this.dormant = all.stream().filter(SyntheticAccount::dormant).toList();
        if (active.isEmpty() || activeDomesticOnly.isEmpty() || dormant.isEmpty()) {
            throw new IllegalStateException("Population too small: raise generator.accounts or the share settings");
        }
    }

    static AccountPopulation create(GeneratorProperties props, Clock clock) {
        // Separate stream from the payment factory, so changing event logic never reshuffles accounts.
        Random rnd = new Random(props.seed() ^ 0x5EED_ACC0L);
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        List<SyntheticAccount> accounts = new ArrayList<>(props.accounts());

        for (int i = 1; i <= props.accounts(); i++) {
            boolean sme = rnd.nextDouble() < 0.2;
            boolean dormant = rnd.nextDouble() < props.dormantShare();
            boolean domesticOnly = rnd.nextDouble() < props.domesticOnlyShare();

            // Retail median around INR 2,500; SME around INR 40,000. Log-normal spread.
            double base = sme ? 40_000 : 2_500;
            BigDecimal median = BigDecimal.valueOf(base * Math.exp(rnd.nextGaussian() * 0.5))
                    .setScale(0, RoundingMode.HALF_UP);

            LocalDate openedOn = today.minusDays(400 + rnd.nextInt(3_000));
            Instant lastActive = dormant
                    ? now.minus(Duration.ofDays(400 + rnd.nextInt(500)))
                    : now.minus(Duration.ofHours(1 + rnd.nextInt(72)));

            int beneficiaries = 3 + rnd.nextInt(6);
            List<String> known = new ArrayList<>(beneficiaries);
            for (int b = 0; b < beneficiaries; b++) {
                known.add(SyntheticIds.beneficiary(rnd));
            }

            Channel channel = sme
                    ? (rnd.nextBoolean() ? Channel.CORPORATE_API : Channel.NET_BANKING)
                    : (rnd.nextDouble() < 0.75 ? Channel.MOBILE_APP : Channel.NET_BANKING);

            accounts.add(new SyntheticAccount(
                    "ACC-%06d".formatted(i), sme ? "SME" : "RETAIL", "IN", domesticOnly, dormant,
                    openedOn, lastActive, median, channel, List.copyOf(known)));
        }
        return new AccountPopulation(accounts);
    }

    List<SyntheticAccount> all() {
        return all;
    }

    SyntheticAccount randomActive(Random rnd) {
        return active.get(rnd.nextInt(active.size()));
    }

    SyntheticAccount randomActiveDomesticOnly(Random rnd) {
        return activeDomesticOnly.get(rnd.nextInt(activeDomesticOnly.size()));
    }

    SyntheticAccount randomDormant(Random rnd) {
        return dormant.get(rnd.nextInt(dormant.size()));
    }
}
