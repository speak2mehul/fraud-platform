# Fraud Platform: multi-agent fraud detection for payments

A reference build of how to add LLM agents to a real-time payments fraud pipeline in a way that holds up in a bank: rules and scoring make the decision, agents explain and investigate, and every answer is grounded, validated, measured and cheap enough to run.

**Status:** week 1 of 26. The local stack and the synthetic payment feed run; the scoring and agent services come next (see [Roadmap](#roadmap)).

## The problem

Indian banks move payments over NEFT, RTGS, IMPS and UPI in seconds, and fraud moves just as fast: mule accounts fed by bursts of small payments, account takeover, amounts split to stay under review limits, dormant accounts woken up and drained. Rules engines catch known patterns, but they raise many false alerts and give terse reasons, so analysts spend most of a case working out *why* it was flagged.

LLM agents can help with exactly that part, but a payments system puts hard limits on them:

- **Decisions must be reproducible.** An auditor must be able to replay why a payment was blocked. A model's free-text judgement can't be the decision.
- **Payments can't wait for a model.** The inline latency budget is a few hundred milliseconds, and the model provider will time out and rate-limit.
- **Personal data has rules.** Account data must be masked before it reaches a prompt, and where it may be processed is a regulatory question (DPDP Act, RBI guidance).
- **Quality has to be measured, not assumed.** An explanation that cites a field that doesn't exist is worse than no explanation.

This project builds the whole path under those limits, end to end, on synthetic data.

## Goals and non-goals

**Goals**
- A streaming pipeline from payment events to a typed, auditable verdict (`ALLOW`, `REVIEW`, `BLOCK`).
- Agents that explain verdicts with citations, summarise cases with memory, and investigate through audited tools (MCP), with a human approving any state change.
- An evaluation harness with ground truth, run on every build: detection quality, explanation faithfulness, latency and cost per case.
- Graceful degradation: when the model is down, payments keep flowing on rules alone.
- Architecture decision records (ADRs) for every significant choice.

**Non-goals**
- Real customer or bank data. Everything is generated; nothing here comes from any employer or client.
- A state-of-the-art ML fraud model. The scorer is deliberately simple; the subject is the architecture around it.
- Letting an LLM decide to block or release a payment.

## Architecture

Target shape at the end of phase 3 (week 19). Built so far: the event generator and the Postgres reference data.

```mermaid
flowchart LR
    GEN[Event generator] -->|payments.raw| SCORE[Rules + risk scorer]
    GEN -->|payments.labels| EVAL[Eval harness]
    REF[("Postgres: ref.accounts,<br/>ref.beneficiaries")] --> SCORE
    VEC[("pgvector: typology notes,<br/>account behaviour vectors")] --> SCORE
    SCORE -->|outbox| DEC[[fraud.decisions]]
    DEC -->|REVIEW / BLOCK| SUP[Supervisor agent]
    SUP --> EXP[Explanation agent<br/>RAG over typologies]
    SUP --> CASE[Case summary agent<br/>memory per case]
    SUP --> INV[Investigator agent<br/>ReAct loop]
    INV -->|MCP tools| TOOLS[Rule engine,<br/>transaction lookup]
    VEC --> EXP
    EXP & CASE & INV --> ROUTE{Model router}
    ROUTE --> SMALL[Small local model<br/>Ollama]
    ROUTE --> LARGE[Hosted model]
    SUP --> HUMAN[Analyst approval]
    DEC --> EVAL
```

How it fits together:

1. **Ingest.** Payment events arrive on Kafka keyed by account, so each account's payments stay in order.
2. **Decide.** A rules engine and a risk score decide the action deterministically, using reference data (dormancy, domestic-only status, registered beneficiaries) and an embedding-distance anomaly signal. Decisions are written through a transactional outbox, so a duplicate event never produces a duplicate decision.
3. **Explain and investigate.** Only `REVIEW` and `BLOCK` cases go to the agents, off the payment's critical path. A supervisor routes work to explanation, case-summary and investigator agents. Explanations must cite real fields and retrieved typology notes; a validator rejects anything else and falls back to a template.
4. **Route models.** Easy cases go to a small local model, ambiguous ones to a larger hosted model. A circuit breaker drops to rules-only explanations when the model fails.
5. **Measure.** Ground-truth labels travel on their own topic that the decision path never reads. The eval harness joins them with decisions and explanations. OpenTelemetry traces record tokens, cost and latency per agent.

### Design principles

Each becomes an ADR in [`docs/adr`](docs/adr) when it is built.

| Principle | Why | ADR |
|---|---|---|
| Rules and score decide; the LLM explains | Reproducible for audit, keeps working when the model is down | ADR 1 (week 6) |
| Exactly-once inside Kafka, transactional outbox for side effects, idempotent consumers | No lost or duplicated decisions | ADR 2 (week 6) |
| LLM calls stay off the payment's critical path | Inline latency budget is a few hundred ms | ADR 1 |
| Route each task to the cheapest model that meets its quality bar; trace cost per case | Cost is an architecture property, not an afterthought | ADR 3 (week 11) |
| Mask account data before any prompt; decide where data may be processed | DPDP Act and RBI obligations | ADR 4 (week 15) |
| Ground truth never reaches the decision path | Honest evals | This README |

## Evaluation targets

Proposed now so the build has something to aim at; they get fixed against the golden set in week 10. "Flagged" means `REVIEW` or `BLOCK`.

| Area | Metric | Target | Measured from |
|---|---|---|---|
| Detection | Recall per fraud pattern (fraud payments flagged) | ≥ 90% for each pattern | Week 2 |
| Detection | Incident recall (incidents with at least one flagged payment) | ≥ 95% | Week 2 |
| Detection | Precision of flagged payments, at a 3% fraud base rate | ≥ 50% | Week 2 |
| Explanation | Cited fields and rule IDs that exist in the input | 100% (hard validator) | Week 2 |
| Explanation | Explanation repeats the rules' action unchanged | 100% | Week 2 |
| Explanation | Judged faithful to input and retrieved notes, on the golden set | ≥ 95% | Week 10 |
| Retrieval | Answers "insufficient information" when no chunk passes the threshold | ≥ 95% of such cases | Week 5 |
| Latency | Inline decision (rules and score), per event | p99 ≤ 200 ms | Week 2 |
| Latency | Explanation, off the critical path | p95 ≤ 5 s | Week 5 |
| Cost | Cost per explained case | Set from the week 1 cost sheet; tracked per trace | Week 11 |
| Resilience | Model outage: fallback takes over, events lost | Within 30 s, zero lost | Week 3 |
| Security | Prompt-injection test suite | 100% blocked | Week 13 |
| Fairness | False-positive rate of any customer segment vs overall | ≤ 1.25x | Week 17 |

## Synthetic data

The event generator publishes about 5 payments a second from a fixed population of 500 accounts (seeded, so a run can be replayed exactly). About 3% of payments belong to one of five injected fraud patterns; in a 100,000-payment test run with the default seed, 2.9% were fraud, across 810 incidents.

| Pattern | What the generator does | Signal a rule can use |
|---|---|---|
| `VELOCITY_BURST` | 6 to 12 payments of INR 500 to 4,999 from one account to new beneficiaries, a few seconds apart | Count per account in a short window, new beneficiaries |
| `NEW_BENEFICIARY_HIGH_AMOUNT` | One payment 8 to 25 times the account's usual amount, at least INR 25,000, to a new beneficiary | New beneficiary and amount above the account's usual range |
| `FOREIGN_IP_DOMESTIC_ACCOUNT` | 1 to 3 payments from a foreign IP on an account the customer keeps domestic-only | `ref.accounts.domestic_only` with a non-IN IP |
| `STRUCTURING` | 3 to 5 round amounts INR 100 to 1,500 under the threshold (default INR 50,000), minutes apart | Repeated near-threshold round amounts |
| `DORMANT_REACTIVATION` | 1 to 3 large payments from an account inactive for over a year, to a new beneficiary | `ref.accounts.status = 'DORMANT'` |

Normal traffic has noise the rules must tolerate: genuine large payments (2% of payments to known beneficiaries), small first payments to new beneficiaries, and foreign IPs from travelling customers who allow international use. Rails follow their limits: UPI up to INR 1 lakh, IMPS up to 5 lakh, RTGS from 2 lakh, NEFT any amount.

**Topics**

| Topic | Key | Value | Read by |
|---|---|---|---|
| `payments.raw` | `accountId` | `PaymentEvent` JSON | Scorer and agents |
| `payments.labels` | `txnId` | `GroundTruthLabel` JSON | Eval jobs only, never the decision path |

```json
{"txnId":"TXN-e528ce89-53e1-c71b-0fed-24439479996b","accountId":"ACC-000369","rail":"UPI","amount":49100.00,
 "currency":"INR","beneficiaryId":"BEN-VGHU4E5E","channel":"MOBILE_APP","ipCountry":"IN","ts":"2026-12-28T04:30:00Z"}
{"txnId":"TXN-e528ce89-53e1-c71b-0fed-24439479996b","accountId":"ACC-000369","pattern":"STRUCTURING",
 "incidentId":"INC-000001","ts":"2026-12-28T04:30:00Z"}
```

**Reference data.** At startup the generator writes the account population to `ref.accounts` and their registered beneficiaries to `ref.beneficiaries` in Postgres, the way a core banking system would hold them. Each account's usual amount is *not* stored: the scorer has to learn it from payment history.

## Run it locally

You need Docker Desktop and JDK 21. Maven is not needed; the wrapper downloads it.

```bash
make up              # Kafka (KRaft) and Postgres 16 with pgvector; creates the topics
make generator       # run the event generator on your laptop
make tail-payments   # in another terminal: watch events arrive
make count           # run twice, 60 s apart: the difference should be about 300
```

Other targets: `make generator-docker` runs the generator as a container, `make tail-labels`, `make topics`, `make ps`, `make down`, `make reset` (deletes data). Ollama starts with `docker compose --profile llm up -d` once week 5 needs it.

Without `make`:

```bash
docker compose up -d --wait kafka postgres && docker compose up kafka-init
./mvnw -pl event-generator -am spring-boot:run
```

Generator settings live under `generator.*` in [`application.yml`](event-generator/src/main/resources/application.yml): rate, seed, account count, fraud rate, dormant and domestic-only shares, structuring threshold.

**Tests** run without Docker: `./mvnw verify`. They check the fraud share, every pattern's shape, rail limits, that dormant and domestic-only accounts only misbehave inside their fraud pattern, replay from the seed, and (against an in-memory Kafka broker) that both topics get correctly keyed JSON with no label leaking into payment events.

## Repository layout

```
docker-compose.yml          Kafka, Postgres + pgvector, topic setup; generator and Ollama behind profiles
infra/kafka/                topic creation script
infra/postgres/init/        pgvector extension, ref.* and eval schemas
fraud-common/               event contracts shared by every service
event-generator/            synthetic payment feed with labelled fraud patterns
docs/adr/                   architecture decision records
docs/notes/                 weekly study notes (model comparison, cost model, ...)
```

## Roadmap

| Weeks | Build |
|---|---|
| 1 | Local stack and synthetic payment generator ✅ |
| 2 | Rules scorer on Kafka; explanation agent returning a typed, validated `Verdict` |
| 3 | Case memory keyed by case ID; Resilience4j fallback to rules-only explanations |
| 4 | pgvector store of fraud typology notes; grounded explanations; anomaly-distance score |
| 5 | Ollama for development; model routing by case difficulty |
| 6 | ADR 1 and ADR 2; transactional outbox; dead-letter topic |
| 7 to 8 | Hand-rolled ReAct investigator; supervisor over four agents with human approval |
| 9 | MCP server for the rule engine and transaction lookup, with tool-level authorisation and audit |
| 10 | Golden set of about 200 cases; precision, recall and faithfulness on every build |
| 11 | Per-agent traces with tokens, cost and latency; dashboard; ADR 3 |
| 12 | Demo of v1 |
| 13 to 14 | OWASP LLM Top 10 audit; prompt-injection tests; input and output validation |
| 15 | ADR 4: DPDP Act and RBI obligations |
| 17 | Bias analysis by segment; audit trail for every decision |
| 18 to 19 | Deploy to AWS (containers, managed Postgres with pgvector, Kafka, Bedrock); SLOs on quality and cost |
| 20 | Hybrid search and reranking; measure the eval change |

## Tech stack

Java 21, Spring Boot 3.5, Spring for Apache Kafka, Spring AI 1.1 (from week 2), LangChain4j (week 8), MCP (week 9), Kafka 4.3 in KRaft mode, Postgres 16 with pgvector, Ollama, Resilience4j, OpenTelemetry. Image versions are pinned in [`.env.example`](.env.example).
