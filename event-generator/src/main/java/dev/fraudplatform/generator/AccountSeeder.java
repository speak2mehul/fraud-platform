package dev.fraudplatform.generator;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Writes the synthetic account population to ref.accounts and ref.beneficiaries, so later services
 * can look up dormancy, domestic-only status and registered beneficiaries. Idempotent: same seed,
 * same rows. If Postgres is not up, it logs a warning and the generator keeps publishing.
 */
@Component
@ConditionalOnProperty(prefix = "generator", name = "seed-accounts", havingValue = "true", matchIfMissing = true)
class AccountSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountSeeder.class);

    private static final String UPSERT_ACCOUNT = """
            INSERT INTO ref.accounts (account_id, segment, home_country, domestic_only, status, opened_on, last_active_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (account_id) DO UPDATE SET
              segment = EXCLUDED.segment, home_country = EXCLUDED.home_country,
              domestic_only = EXCLUDED.domestic_only, status = EXCLUDED.status,
              opened_on = EXCLUDED.opened_on, last_active_at = EXCLUDED.last_active_at
            """;

    private static final String UPSERT_BENEFICIARY = """
            INSERT INTO ref.beneficiaries (account_id, beneficiary_id, added_on)
            VALUES (?, ?, ?)
            ON CONFLICT (account_id, beneficiary_id) DO NOTHING
            """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final AccountPopulation population;

    AccountSeeder(JdbcTemplate jdbc, TransactionTemplate tx, AccountPopulation population) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.population = population;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<Object[]> accounts = new ArrayList<>();
        List<Object[]> beneficiaries = new ArrayList<>();
        for (SyntheticAccount a : population.all()) {
            accounts.add(new Object[] {a.accountId(), a.segment(), a.homeCountry(), a.domesticOnly(), a.status(),
                    Date.valueOf(a.openedOn()), Timestamp.from(a.lastActiveAt())});
            for (String b : a.knownBeneficiaries()) {
                beneficiaries.add(new Object[] {a.accountId(), b, Date.valueOf(a.openedOn())});
            }
        }
        try {
            tx.executeWithoutResult(status -> {
                jdbc.batchUpdate(UPSERT_ACCOUNT, accounts);
                jdbc.batchUpdate(UPSERT_BENEFICIARY, beneficiaries);
            });
            log.info("Seeded {} accounts and {} beneficiaries into ref.*", accounts.size(), beneficiaries.size());
        } catch (DataAccessException e) {
            log.warn("Skipped account seeding, Postgres not reachable ({}). Start it with: docker compose up -d", e.getMessage());
        }
    }
}
