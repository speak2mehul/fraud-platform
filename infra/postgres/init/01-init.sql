-- Runs once, the first time the Postgres volume is created.
-- To re-run: docker compose down -v && docker compose up -d

CREATE EXTENSION IF NOT EXISTS vector;          -- pgvector, used from week 4

-- Reference data: the bank's view of each synthetic account, seeded by the event generator.
-- The week 2 rules scorer reads it for dormancy, domestic-only and new-beneficiary checks.
CREATE SCHEMA IF NOT EXISTS ref;

CREATE TABLE IF NOT EXISTS ref.accounts (
    account_id      text        PRIMARY KEY,
    segment         text        NOT NULL,           -- RETAIL or SME
    home_country    char(2)     NOT NULL,
    domestic_only   boolean     NOT NULL,           -- customer has not enabled international use
    status          text        NOT NULL,           -- ACTIVE or DORMANT
    opened_on       date        NOT NULL,
    last_active_at  timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS ref.beneficiaries (
    account_id      text        NOT NULL REFERENCES ref.accounts (account_id),
    beneficiary_id  text        NOT NULL,
    added_on        date        NOT NULL,
    PRIMARY KEY (account_id, beneficiary_id)
);

-- Evaluation data (golden set, ground truth sinks) arrives in week 10.
CREATE SCHEMA IF NOT EXISTS eval;
