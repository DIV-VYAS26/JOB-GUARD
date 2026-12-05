# JobGuard development status

Last updated: 2026-12-05 (Asia/Kolkata).

## Permanent STRICT ₹0 COST POLICY

1. JobGuard is a zero-budget student project. The user must not be charged any
   money. This is a permanent project constraint.
2. Prefer completely free and open-source technologies.
3. Free-tier and free-trial services are allowed only when their usage limits,
   expiration, billing requirements, and potential charges are understood and
   zero-cost operation can be guaranteed.
4. Never create paid resources, enable billing, upgrade plans, or activate
   subscriptions without the user's explicit approval. Approval of a technology
   or development task is not approval to incur charges.
5. Never assume Google Cloud, Supabase, Razorpay, or an email service is free.
   Verify current official pricing and applicable terms before proposing use;
   record the source, verification date, limits, and cost risks in `CODEX.md`.
6. Never intentionally exceed free-tier limits.
7. Before any cloud deployment, explain whether billing is required, free usage
   limits, possible charges, whether a hard ₹0 spending cap exists, and how to
   stop or delete resources. Obtain explicit approval before proceeding.
8. Budget alerts are NOT spending caps.
9. If zero-cost operation cannot be guaranteed, STOP the cost-risking action and
   propose a safer alternative. Do not treat unused free quota or budget alerts
   as a guarantee. Paid operation requires an explicit user-approved change to
   this policy, not merely approval to deploy.
10. Never deploy or create external resources automatically. Each such action
    requires explicit user approval and must satisfy this policy.

Java + Spring Boot, Supabase PostgreSQL, Razorpay Test Mode, Google Cloud SDK,
Google Cloud Workflows, Google Cloud Run, and React + TypeScript are planned
technologies, not permission to activate paid services. Cloud integrations may
need to be deferred or replaced to satisfy the ₹0 constraint.

This documentation change does not verify any service's pricing or authorize
billing, subscriptions, deployments, external resources, or dependency installs.

## Repository and current milestone

**Current database-testing decision (Phase 2K, 2026-12-05):** use free native
local PostgreSQL on macOS, without Docker. Supabase Free remains the PLANNED cloud
target, not connected or authorized. Neon and Aiven are out of scope unless the
user explicitly requests them again; their earlier proposals below are historical
and superseded. Local installation, bootstrap SQL, connections and migrations
still require separate approval. The explicit local-loopback harness mode is now
implemented and database-free tested; no real PostgreSQL assessment/migration has
run. PostgreSQL 19.0 from Postgres.app 3.0 is the installed local candidate; PG17
is not required. The Phase 2K contract below supersedes earlier setup proposals.

- Active project and verified Git root: `/Users/divvyas/jobguard`.
- Origin: `https://github.com/DIV-VYAS26/JOB-GUARD.git`; `main` tracks `origin/main`.
- Phase 1 lifecycle and retry policy are implemented, verified, and committed as
  `426c90b`. Phase 2A supplies an unapplied schema. Phase 2B implements the JDBC
  submission/read foundation with mock-based tests; no real database integration
  or running persistence is configured. Phase 2C recorded dated cost research.
  Phase 2D now supplies an opt-in, compiled PostgreSQL integration-test harness;
  its database tests have NOT been executed. Managed-provider compatibility review
  identified blockers. Phase 2F now pins client TLS, checks reachable role risks,
  and adds a separate read-only assessment profile. Phase 2G additionally hardens
  pre-connection logging and partial-setup rollback and tests combined-profile
  refusal. Neither database mode has run.
  Provider defaults remain unsuitable; see the Phase 2F section below.
- Existing history is preserved. The original `/Users/divvyas/jobqueue` folder and
  parent Git repository are out of scope. No staging, commits, pushes, external
  database connections, or cloud actions are authorized in Phase 2F. The test-only
  PostgreSQL driver and Maven integration-test configuration are authorized;
  provisioning, connection, migration execution, staging and publishing are not.

## Implemented features

- Java 21 compilation target; Spring Boot 3.5.16; Maven Wrapper pins Maven 3.9.11.
- Spring Boot application with `GET /health` returning HTTP 200 and JSON
  `{"status":"UP"}`. This is HTTP liveness, not database or worker readiness.
- Application name `jobguard`; server port `${PORT:8080}`.
- Direct dependencies: Spring Web, Spring JDBC starter, and Spring Boot Test
  (test scope only). Spring Boot manages versions; no existing version changed.
- `JobState` defines PENDING, PROCESSING, RETRY_WAIT, COMPLETED, and DEAD.
  `canTransitionTo` checks legality and `transitionTo` returns the accepted next
  enum value or throws `IllegalStateException`; no mutable job entity exists yet.
- Only these transitions are allowed: PENDING -> PROCESSING; PROCESSING ->
  COMPLETED, RETRY_WAIT, or DEAD; RETRY_WAIT -> PROCESSING. Self-transitions and
  every outgoing terminal-state transition are rejected. Null targets are rejected.
- Immutable plain-Java `RetryPolicy` validates maximum total attempts, positive
  initial delay, whole-number multiplier >= 1, and maximum delay >= initial delay.
- `isExhausted` accepts nonnegative completed-attempt counts and returns true at
  or above the total-attempt limit. `delayAfterFailure` rejects unstarted and
  exhausted attempt numbers; it returns deterministic capped exponential backoff.
- Shared `.gitignore` now protects local tooling, cloud configuration, service-account
  key filenames, private keystores, existing environment files, and build output.
  Local `.git/info/exclude` remains intact; no existing files were removed.

## Phase 2B implemented persistence foundation

- `JobSubmission`: immutable input with validated job type/key, 64-KiB UTF-8 input
  bound, 90-day persisted policy cap, supported timestamp bounds, and upward
  microsecond normalization of explicit schedules. JSON syntax/object validation
  happens in repository submission before any transaction or SQL call.
- `StoredJob`: immutable read snapshot of all jobs columns, including retry policy,
  nullable due/terminal/ownership timestamps, and current attempt count. No mutable
  worker entity or attempt-writing API was added. DTO toString methods redact
  payload/key/ownership values; do not log SQL parameters or raw payloads.
- `JdbcJobRepository`: named-parameter SQL submits PENDING jobs at attempt_count=0,
  reads by UUID or `(job_type, idempotency_key)`, preserves all retry-policy fields,
  and returns an existing job or a safe IdempotencyConflictException for duplicates.
  No repository interface/service layer was introduced without a need.
- `JobPersistenceConfiguration`: opt-in via `jobguard.persistence.enabled=true`,
  requires an explicitly supplied DataSource, uses the same DataSource for JDBC
  and JdbcTransactionManager, and rejects incompatible participating transactions.
- Default configuration sets persistence.enabled=false, excludes Boot's
  DataSourceAutoConfiguration, and disables automatic SQL initialization. Neither
  a URL nor credentials are supplied. Setting a URL alone cannot activate a
  DataSource with this configuration. Enabling persistence without a supplied
  DataSource fails startup rather than silently creating a connection.
- Dependency added: `spring-boot-starter-jdbc` 3.5.16 (managed), bringing Spring JDBC
  and transactions 6.2.19 and HikariCP 6.3.3 transitively. No PostgreSQL driver, JPA,
  Flyway, Redis, Kafka, embedded database, system software, or cloud tooling added.

### Submission and transaction semantics implemented

- Validate required inputs, single-object JSON, duplicate JSON field names, trailing
  tokens, input byte size, retry snapshot limits, key/type shape, and schedule before
  opening the submission transaction. Invalid JSON errors omit parser causes and
  payload fragments. PostgreSQL remains authoritative for JSONB numeric/Unicode
  compatibility and canonical stored-text size; those are not proven by Jackson.
- Use TransactionTemplate with READ COMMITTED and REQUIRED propagation. New
  submissions are committed before returning when no outer transaction exists;
  within a compatible outer transaction, final commit belongs to the caller.
  Configured JdbcTransactionManager validates existing isolation/read-only settings.
  An outer owner must explicitly declare READ COMMITTED and be writable; stricter
  OR unspecified isolation is conservatively rejected before submission SQL.
  A manually constructed repository must use a matching transaction manager and
  JDBC DataSource; mock tests cannot prove physical connection sharing.
- Insert with application UUID and explicit PENDING/zero attempts, returning the
  actual stored row (including database timestamps). Both initial scheduled_at and
  next_attempt_at use the same normalized explicit time or transaction timestamp.
  No attempts are created until future claiming consumes an execution attempt.
- Use the existing partial unique index with targeted ON CONFLICT DO NOTHING.
  A NULL key causes independent inserts. A conflict triggers a SEPARATE SELECT
  in the same READ COMMITTED transaction, with PostgreSQL JSONB equality computed
  against a bound payload. Do not implement Java textual/JsonNode equality as a
  replacement for database JSONB semantics.
- Accept a duplicate only if JSONB payload, every retry-policy field, and any
  explicitly provided normalized schedule match. An omitted schedule accepts the
  original schedule. The existing job is returned in its current state, including
  terminal states; no overwrite, attempt reset, or restart occurs.
- Expected input mismatch is returned as an internal SubmissionOutcome from the
  transaction callback, then IdempotencyConflictException is thrown AFTER that
  callback boundary. The repository therefore does not mark a participating outer
  transaction rollback-only for a caught business conflict. Catch it inside the
  owning transaction to preserve other work; if it escapes an outer transactional
  boundary, that owner's normal rollback rules still apply. No REQUIRES_NEW,
  savepoint, or weakened global rollback-on-failure setting is used.
- Missing conflict winner raises DataRetrievalFailureException rather than success
  (possible future concurrent deletion); caller retry policy is not implemented.
  Commit errors propagate. Ambiguous outcomes require reconciliation by key;
  unkeyed submission retries can create independent jobs.
- Reads are single parameterized statements returning Optional.empty when absent;
  no multi-statement snapshot transaction is needed for these lookup operations.
- Mapping uses UUID, JobState, exact Duration nanoseconds, OffsetDateTime->Instant,
  and explicit nullable ownership/terminal fields. Wire compatibility still needs
  testing with the actual PostgreSQL JDBC driver later.

## Tests and verified results

### Current Phase 2B transaction review — 2026-12-04

Reviewed migration, repository SQL, Spring transaction participation, input models,
configuration, and all persistence tests. No PostgreSQL connection or execution.

Findings:

- The expected duplicate-key SQL-abort concern does NOT apply to the current
  targeted `ON CONFLICT (job_type, idempotency_key) WHERE idempotency_key IS NOT NULL
  DO NOTHING RETURNING ...` strategy. It handles the partial unique index conflict
  without raising a unique-violation error. No catch-and-SELECT after a plain
  INSERT/unique-violation exists. No savepoint is needed for the handled conflict.
- PostgreSQL READ COMMITTED may let DO NOTHING skip a row invisible to the INSERT's
  snapshot. The existing SEPARATE lookup statement obtains a fresh snapshot and
  can see the committed winner (assuming retention/visibility and no concurrent
  deletion). Do not combine these into a single snapshot/CTE fallback SELECT.
  Real uniqueness, wait/rollback races, and visibility have not been executed here.
- Actual unrelated SQL errors (CHECK violations, malformed/unsupported JSONB,
  permission errors, non-arbitrated unique violations, etc.) are NOT suppressed.
  They can abort PostgreSQL's transaction and must propagate for rollback. The
  repository must not attempt another SELECT in that failed transaction.
- Found and fixed a separate Spring defect: the business mismatch exception was
  thrown inside a REQUIRED TransactionTemplate callback, so even catching it in
  the outer owner left that transaction rollback-only. Reproduced with the actual
  Spring JdbcTransactionManager over MOCK JDBC Connection/DataSource objects:
  the initial 8-case regression run had 3 failures (payload/policy/schedule cases).
- Minimal production fix: return the mismatch as data from the callback and throw
  the business exception afterward. SQL, schema, REQUIRED propagation, isolation,
  ownership model, parameter binding, and dependency versions are unchanged.
  Updated existing mismatch tests from rollback requests to normal callback
  completion. Real SQL/data-access errors still request rollback; no blanket
  no-rollback rule or separate physical submission transaction was introduced.
- Same-request duplicate returns the existing UUID; changed payload/policy/explicit
  normalized schedule conflicts; omitted schedule accepts the existing one;
  unkeyed submissions use independent UUIDs. These branches are unit-tested, not
  real simultaneous PostgreSQL-session tests.
- Bound string payloads use CAST(... AS jsonb); equality is delegated to PostgreSQL,
  not Java string/tree comparison. UUID objects and OffsetDateTime/timestamptz
  mapping match the intended PostgreSQL types. Actual driver behavior, JSONB
  equality/numeric limits, and timestamp transport still require integration tests.

Historical Phase 2B final command: `./mvnw test` -> **132 tests, 0 failures, 0 errors, 0 skipped;
BUILD SUCCESS**. Breakdown: lifecycle 31, retry 38, repository 30, submission 18,
configuration 3, application 2, transaction-participation 10.

New transaction tests use Spring 6.2.19's real transaction manager/template but
MOCK database connections and mocked query results. They verify caught conflicts
leave outer status usable, no early physical commit request occurs while joined,
uncaught conflicts roll back at the owner boundary, data-access failures mark
rollback-only, and read-only/stricter/unspecified isolation is rejected before SQL.
They do NOT prove PostgreSQL commit/rollback, unrelated rows surviving, SQL syntax,
unique-index arbitration, lock waits, or concurrent request outcomes.

Logs: `/private/tmp/jobguard-phase2b-tx-before.log` (regression reproduction),
`/private/tmp/jobguard-phase2b-tx-after.log` (intermediate missing matcher-import
compilation error, corrected), `/private/tmp/jobguard-phase2b-tx-final.log`
(final successful suite). No dependency changes, database connections, resources,
staging, commits, or pushes occurred. Pending Phase 2A/2B work is preserved.

Official references consulted for static reasoning:
- PostgreSQL INSERT/conflict semantics:
  https://www.postgresql.org/docs/17/sql-insert.html
- PostgreSQL READ COMMITTED and fresh statement snapshots:
  https://www.postgresql.org/docs/17/transaction-iso.html#XACT-READ-COMMITTED
- Exact Spring TransactionTemplate implementation:
  https://github.com/spring-projects/spring-framework/blob/v6.2.19/spring-tx/src/main/java/org/springframework/transaction/support/TransactionTemplate.java
- pgJDBC OffsetDateTime mapping:
  https://jdbc.postgresql.org/documentation/query/#using-java-8-date-and-time-classes

Remaining verification: execute the migration in a separately approved strictly
zero-cost PostgreSQL environment, then exercise two-session same/different keyed
requests with the winner committing and rolling back, unkeyed inserts, duplicate
visibility, concurrent retention/deletion, and unrelated outer work after caught
conflicts. Verify incompatible isolation/read-only behavior and real SQL-error
abort/recovery on the actual driver. Supabase pricing/billing risks are still
unverified; do not connect or provision automatically.

### Earlier Phase 2B foundation verification — 2026-12-04

Ran `./mvnw test` online with authorized JDBC artifacts resolved from Maven Central.
The first build failed test compilation because a new AssertJ assertion used an
unsupported overload. Corrected that test without changing dependency versions;
no tests executed in that first build. The next run passed 120 tests; after adding
commit-error and offset/nanosecond mapping coverage, the FINAL run passed:

| Test class | Tests | Failures | Errors | Skipped |
| --- | --- | --- | --- | --- |
| JobStateTests | 31 | 0 | 0 | 0 |
| RetryPolicyTests | 38 | 0 | 0 | 0 |
| JdbcJobRepositoryTests | 30 | 0 | 0 | 0 |
| JobSubmissionTests | 18 | 0 | 0 | 0 |
| JobPersistenceConfigurationTests | 3 | 0 | 0 | 0 |
| JobGuardApplicationTests | 2 | 0 | 0 | 0 |
| **Total** | **122** | **0** | **0** | **0** |

BUILD SUCCESS. Final log: `/private/tmp/jobguard-phase2b-tests-final.log`;
initial compilation log: `/private/tmp/jobguard-phase2b-tests.log`.
Existing Phase 1 tests were unchanged. Health HTTP and the new no-DataSource/no-
repository startup assertion passed. Configuration tests verify disabled wiring,
fail-fast missing DataSource, and opt-in wiring with a mocked DataSource that
receives no calls. No PostgreSQL connection was opened.

Repository tests invoke the real row mapper over mocked ResultSets and inspect
bound parameters, empty/present reads, all states/nullable fields, duplicate
outcomes, normalized schedules, input rejection, transaction definition, commit,
and rollback REQUESTS. The database and transaction manager are mocked: these
tests do NOT prove SQL syntax, JSONB equality, partial-index conflict behavior,
physical commit/rollback, constraints, isolation, locking, or concurrent ownership.
Schema compatibility review remains static only. The migration has not executed.
`git diff --check` and pending-file whitespace/scope/credential-pattern checks
passed; no files staged, committed, or pushed.

### Earlier Phase 2A verification — 2026-12-04

- Ran `./mvnw -o test` in this repository using the existing Maven cache:
  **70 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
- Breakdown: JobStateTests 31, RetryPolicyTests 38, health integration test 1.
  Log: `/private/tmp/jobguard-phase2a-tests.log`.
- SQL received static review against PostgreSQL documentation only. It was NOT
  executed or validated by a PostgreSQL parser/server. Java tests do not exercise
  the migration, constraints, indexes, locking, or repository transactions.
- No dependencies, Phase 1 Java files, or application configuration changed.
  The migration is merely copied as a classpath resource; Flyway is absent.
- Reviewed whitespace, secrets/scope, and Git status. Only CODEX.md and the new
  migration are pending; the index remains empty. No files staged or published.

### Earlier Phase 1 verification — 2026-12-04

Earlier verification ran the following online commands from this repository with
explicit user approval to download standard Maven build/test artifacts:

```sh
./mvnw -Dtest=JobStateTests,RetryPolicyTests test
./mvnw test
```

| Run | Tests | Failures | Errors | Skipped | Result |
| --- | --- | --- | --- | --- | --- |
| Focused Phase 1, before hardening | 63 | 0 | 0 | 0 | BUILD SUCCESS |
| Full suite, before hardening | 64 | 0 | 0 | 0 | BUILD SUCCESS |
| Full suite, after hardening (`./mvnw test`) | 70 | 0 | 0 | 0 | BUILD SUCCESS |

- Latest full-suite breakdown: JobStateTests 31; RetryPolicyTests 38;
  JobGuardApplicationTests 1. Fresh hardening run: December 4, 2026, 16:13 IST.
  All existing tests were retained; six new retry cases passed.
- The missing Surefire provider was resolved from Maven Central over HTTPS:
  `surefire-junit-platform:3.5.6`, `common-java5:3.5.6`,
  `junit-platform-launcher:1.12.2`, and associated POMs were downloaded.
- The bounded hardening follow-up added tests only; production JobState and
  RetryPolicy are unchanged. No POM/dependency-version changes, system installs,
  cloud actions, or billing changes occurred. Tests used local execution;
  the full suite opened a local random HTTP port.
- Logs: `/private/tmp/jobguard-phase1-focused-online.log` and
  `/private/tmp/jobguard-phase1-full-online.log` (earlier verification), and
  `/private/tmp/jobguard-phase1-hardening-tests.log` (latest run). Surefire reports
  are under ignored `target/surefire-reports/`.
- `git diff --check` passed. Reviewed the pending Phase 1 source/tests and CODEX
  changes; no files were staged, committed, or pushed.
- The earlier offline test attempt was blocked by the uncached provider; that
  test-execution blocker is now resolved. Packaging and `clean verify` were not
  run, so these test results are not a claim of deployment/package validation.

Verified unit coverage:

- All 5 legal and 20 illegal state pairs, including every terminal/self-transition;
  terminal-state classification and null-target rejection.
- Initial retry delay, exponential growth, exact/above-cap delays, nanosecond
  precision, constant backoff, and repeatable calculation. Added five valid-policy
  cases asserting nondecreasing delays and initial/maximum bounds, plus the
  fractional-second sequence 1.75 -> 3.5 -> 5 seconds with a 5-second cap.
- The two enormous-attempt-count regression tests now have generous 10-second
  JUnit timeouts on separate test threads.
- Exhaustion before/at/above the maximum, one-total-attempt policy, invalid attempt
  numbers, invalid/null durations, invalid limits, and invalid multipliers.
- Integer.MAX_VALUE attempt limits, Long.MAX_VALUE multiplier, and Duration
  multiplication overflow without converting the delay to a long nanosecond count.

### Hardening and Maven integrity verification

- Before editing `.gitignore`, inspected all tracked filenames and screened their
  contents for common credential markers; no matches were found. This is a focused
  check, not a guarantee that every possible secret can be detected.
- Verified representative cloud/key/tooling paths match tracked `.gitignore` rules;
  source, tests, documentation, wrapper files, and `.env.example` remain eligible
  for tracking. Existing ignore rules were preserved verbatim.
- Exact configured distribution remains Maven 3.9.11 ZIP:
  `https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.11/apache-maven-3.9.11-bin.zip`.
- On 2026-12-04, downloaded those exact bytes into memory (no installation) and
  matched SHA-512 against the authoritative Apache release checksum:
  `https://archive.apache.org/dist/maven/maven-3/3.9.11/binaries/apache-maven-3.9.11-bin.zip.sha512`.
- Apache publishes SHA-512 for this archive. After that independent comparison
  passed, computed SHA-256 from the verified ZIP bytes and configured
  `distributionSha256Sum=0d7125e8c91097b36edb990ea5934e6c68b4440eef4ea96510a0f6815e7eeadb`.
  This is a derived SHA-256 of the verified official distribution, not a claim that
  Apache published a separate SHA-256 file. Evidence metadata is in
  `/private/tmp/jobguard-maven-checksum-verification.json`.
- Current tests reused cached Maven. A fresh wrapper bootstrap was not attempted;
  the checksum setting protects future ZIP downloads, not an existing Maven cache.

### Historical evidence — not current test results

Earlier audit of the matching foundation in `/Users/divvyas/jobqueue` found a
November 15 report with 1 passing health test and verified the old JAR's health
response on December 4. Those results do not validate the new Phase 1 code.
The earlier offline `clean verify` also lacked `maven-clean-plugin:3.4.1`;
that command was not repeated during Phase 1.

## Architecture decisions and boundaries

### Implemented decisions

- Domain behavior is plain Java in `com.jobguard.job`, independent of Spring,
  persistence, wall clocks, scheduling, and external services.
- State and retry decisions remain separate. A future service must decide whether
  a failure transitions PROCESSING -> RETRY_WAIT or PROCESSING -> DEAD using the
  policy; the enum alone does not know attempt counts.
- maxAttempts includes the first execution. Before execution, completed attempts
  are 0. The first failed execution completes attempt 1. If another attempt is
  available, delay after failed attempt n is
  `min(maxDelay, initialDelay * multiplier^(n - 1))`.
- Example: maxAttempts=5, initialDelay=2 seconds, multiplier=2, maxDelay=10 seconds
  yields retry delays 2, 4, 8, 10 seconds after failures 1 through 4. Failure 5
  exhausts the policy; no delay is returned.
- Multiplier is an integer long >= 1; fractional growth is not supported. A value
  of 1 gives constant backoff and returns immediately even for huge attempt counts.
- Duration multiplication preserves nanoseconds. Positive overflow saturates at
  maxDelay; repeated multiplication stops at the cap. For multipliers >= 2,
  Duration's bounded range means even huge attempt numbers require few iterations.
- No jitter, sleeping, scheduling, worker claims, lease expiry, recovery code,
  mutable job entity, applied database schema, or new REST endpoints exist.
  Phase 2A now supplies an unexecuted schema design described below.

### Planned; not implemented or authorized

- Spring JDBC is the preferred Phase 2 persistence approach. Explicit SQL makes
  atomic claims, affected-row ownership checks, and short transaction boundaries
  visible without ORM entity/proxy lifecycle complexity. Use parameterized SQL
  and a Spring transaction boundary; keep domain classes independent of JDBC.
  README still lists JPA/Hibernate and needs an approved reconciliation later.
  JDBC is now implemented as described above; PostgreSQL driver and Flyway
  dependencies remain absent. All worker/attempt mutation contracts below remain
  design only, not implemented.
- JobGuard will own durable state, claiming, attempts, retries, leases, and recovery;
  target at-least-once execution with idempotent effects.
- Workflows will coordinate email-specific steps; JobGuard must track execution
  and final outcomes rather than treating workflow startup as delivered email.
- Verify Razorpay signatures over raw bytes and atomically store deduplicated
  payment events and email jobs. Email delivery needs stable idempotency identifiers.
- All cloud choices remain subject to the permanent ₹0 policy above.

## Current blockers and constraints

- No remaining Phase 1 test-execution blocker or observed test failure. Future
  dependency downloads still require approval; this task authorized the Maven
  artifacts needed for these verification runs only.
- No real database connection, executed migration, attempt persistence, claim/
  completion/heartbeat/recovery operations, job REST API, payment/email, frontend,
  or deployment exists. The submission/read repository is implemented but disabled
  by default and unverified against PostgreSQL. Real integration needs separate
  approval and a verified zero-cost development/test option.
- Cloud account/resource availability is unverified. Current official Supabase
  and Neon plan findings are recorded in Phase 2C below; they are not permission
  to connect, provision, upgrade, or add payment details. Other planned services'
  pricing remains unverified.
- Phase 1 was committed/pushed with approval. Do not stage, commit, or push
  Phases 2A/2B; the current task explicitly prohibits those operations.

## Planned integrations and roadmap

1. Phase 1: lifecycle and retry policy — implemented and hardened; latest full
   suite has 70 passing tests, no failures, errors, or skips. Earlier focused run
   had 63 passing tests before the six new hardening cases.
2. Phase 2: PostgreSQL persistence — Phase 2A schema/contracts remain unapplied;
   Phase 2B JDBC submission/read foundation implemented and mock-tested. Real
   database integration is pending. Supabase is PLANNED and NOT CONNECTED.
3. Phase 3: background workers, retries, leases, recovery — not started.
4. Phase 4: REST job submission and monitoring APIs — not started.
5. Phase 5: Razorpay Test Mode webhooks — not started.
6. Phase 6: Google Cloud Workflows and email integration — not started.
7. Phase 7: React + TypeScript dashboard — not started.
8. Phase 8: deployment feasibility confirmation and reliability tests — not started.
   A strict ₹0 feasibility gate is required before each external integration,
   including Phases 2 and 6; do not defer the first cost check until Phase 8.

Google Cloud SDK/Run, email-provider selection, secure credentials, IAM, and any
managed secrets also remain planned. No service is claimed to be free. Verify
current official pricing and guarantees before proposing use; stop and offer a
safer alternative if ₹0 cannot be guaranteed. No Docker, WSL, or Linux install.

## Phase 2A PostgreSQL design (unapplied)

Migration: `src/main/resources/db/migration/V1__create_jobs_and_attempts.sql`.
Uses PostgreSQL 14+ syntax with no extension or UUID-generation dependency;
actual PostgreSQL/Supabase version must be verified before any execution.
A private `jobguard` schema and schema-qualified tables avoid reliance on
`search_path`. PUBLIC schema/table privileges are revoked in the design. No
roles, users, credentials, RLS policies, or external resources were created.

### Tables and enforced row invariants

- `jobs.id`: application-generated UUID primary key. `job_type`: bounded handler
  identifier, never an arbitrary executable class/command. `payload`: JSONB object,
  at most 64 KiB in canonical textual UTF-8 representation. Validate incoming
  bytes and job-specific payload schema too; no arbitrary secrets in payloads.
- `status`: text constrained to the five exact JobState names. Text + CHECK is
  deliberately simpler to evolve than a database enum. Row CHECKs enforce valid
  state shapes, NOT historical transitions; future conditional SQL must enforce
  the same transition graph as JobState. Terminal jobs cannot restart.
- `attempt_count`: number of committed started attempts, initially 0. It must be
  between 0 and `max_attempts`; max includes the first execution. PENDING has 0,
  all other states have at least 1, RETRY_WAIT must have remaining capacity.
- Immutable policy snapshot: positive bigint nanosecond initial/max delays and
  bigint multiplier >= 1. Proposed persisted max delay is 90 days; this is an
  operational restriction, not a change to the wider Java Duration domain.
- `scheduled_at`: original requested eligibility time, immutable. `next_attempt_at`:
  due time for PENDING/RETRY_WAIT only. Initially equal to scheduled_at; NULL
  during PROCESSING or terminal states. An explicitly supplied scheduled_at must
  also populate next_attempt_at on insert; its default does not copy another field.
- `created_at`, `updated_at`, `last_started_at`, `finished_at`: timestamptz. The
  repository updates updated_at on every mutation; there is no auto-update trigger.
  Finished time is present only for COMPLETED/DEAD, and cleared ownership fields
  are required outside PROCESSING. DEAD may occur early for non-retryable failure.
- `worker_id`, unique-per-attempt `claim_token`, `lease_expires_at`: present together
  only for PROCESSING. worker_id is diagnostic, not an authorization credential;
  a fresh unpredictable UUID claim token identifies each ownership epoch.
- Optional idempotency key: partial unique index on `(job_type, idempotency_key)`
  for non-NULL keys. Exact/case-sensitive single-project scope, retained for the
  lifetime of the row. NULL permits independent submissions. Keys are bounded;
  avoid embedding personal information. Multi-tenant scoping is not implemented.
- `job_attempts`: UUID PK; job_id FK with ON DELETE RESTRICT; unique
  `(job_id, attempt_number)` and unique claim_token. The composite index also
  supports attempt history and FK lookups. A partial unique index permits at most
  one RUNNING attempt per job. Attempt numbers start at 1, never reused.
- Attempt outcomes: RUNNING (completion NULL), SUCCEEDED, FAILED, ABANDONED
  (completion required). These are attempt outcomes, not additional JobState values.
  Failure fields are allowed only for FAILED/ABANDONED: bounded application-owned
  code and curated summary. Never persist raw exception/provider/payload data.
  Length checks cannot guarantee redaction; use allowlisted safe messages later.
- Finalized attempt rows are immutable by repository contract. No cascade deletion;
  retention/purge policy requires a separate design and idempotency review.

Indexes: partial `(next_attempt_at, created_at, id)` for claimable states;
partial `(lease_expires_at, id)` for PROCESSING recovery; submission and running
attempt uniqueness as above. No volatile time cutoff in index predicates and
no speculative JSON GIN index. Query plans remain unverified until real tests.

Cross-table invariants deliberately require repository transactions: job count
matches the latest attempt number; a PROCESSING job matches exactly one RUNNING
attempt with the same worker/token/start time; all other jobs have no RUNNING
attempt; attempts never exceed the snapshot maximum; policy/payload fields do not
change during execution. Row CHECKs cannot enforce those relationships. No trigger
or stored worker routine is supplied; runtime credentials must not permit bypass
through browser/public SQL access. Roles/grants need review before use.

### Claim and ownership transaction contract (not worker implementation)

Use READ COMMITTED, one JDBC connection/transaction, parameter binding, bounded
batches, and consistent lock order: jobs row first, then its attempt. A candidate
selection shape is:

```sql
SELECT id
FROM jobguard.jobs
WHERE status IN ('PENDING', 'RETRY_WAIT')
  AND next_attempt_at <= statement_timestamp()
  AND attempt_count < max_attempts
ORDER BY next_attempt_at, created_at, id
LIMIT :batch_size
FOR UPDATE SKIP LOCKED;
```

While holding the row lock, revalidate eligibility, capture current database time
once after lock acquisition, increment attempt_count, set PROCESSING with a new
claim token/worker/lease, clear next_attempt_at, update timestamps, and insert the
matching RUNNING attempt. Commit all or roll back all. Only dispatch a handler
AFTER commit. A rollback consumes no attempt; a committed claim consumes one even
if the process dies immediately before invoking the handler. This conservative
logical-start definition is necessary because DB commit and actual execution
cannot be atomic. It bounds crash loops at the cost of occasionally consuming an
attempt without useful work. Claim only work the executor can start promptly.

Two workers cannot commit valid ownership for the same row using this protocol:
row locks serialize claim/update; SKIP LOCKED lets another worker choose other
rows, and the unique RUNNING index supplies an additional guard. It does not
promise strict FIFO/fairness. Never hold a database transaction across handler or
network execution. An ambiguous commit must be reconciled by claim token before
starting work; do not simply dispatch again or consume another attempt.

For completion/failure/heartbeat: lock job first, capture fresh DB time, and
require `status = PROCESSING`, matching token AND attempt_count, and
`lease_expires_at > db_now`. Validate the matching RUNNING attempt. Zero matching
rows means lost/expired ownership: do not record success or renew an expired
lease. Finalize attempt and job in one transaction. Success -> COMPLETED;
retryable failure -> RETRY_WAIT if capacity remains; exhausted/permanent failure
-> DEAD. Clear all owner/lease fields and set due/finished times accordingly.
Use affected-row checks; never update by job ID alone. A retried completion after
an ambiguous commit must inspect the finalized same-token attempt before deciding
its result; it must not transition a terminal job again.

Lease duration/heartbeat interval remain operational settings to review; suggested
starting point is a 60-second lease with 20-second heartbeats. Use database time,
not worker clocks. Renew only current unexpired ownership, with bounded renewal
and timestamp calculations. Lease duration is not a guarantee of handler timeout.
Clock jumps and pauses can still expire live work; monitor and stop dispatch when
the worker cannot safely renew. Do not claim an unbounded backlog into memory.

### Recovery, retries, and attempt accounting

Recovery locks expired PROCESSING rows with SKIP LOCKED, rechecks expiration after
locking using fresh DB time, and verifies the matching RUNNING attempt. Mark it
ABANDONED with completion/recovery time and a safe LEASE_EXPIRED code. Do not
increment attempt_count during recovery: the crashed attempt already counted.
If count < max, apply PROCESSING -> RETRY_WAIT, calculate delay from that failed
attempt number, set next_attempt_at from recovery time + delay, and clear ownership.
Otherwise apply PROCESSING -> DEAD and set finished_at. Both updates commit
atomically. The next claim increments the count and creates a NEW attempt/token.

No new state or recovery transition is needed. Once an abandoned attempt is
finalized, pass its number to the existing RetryPolicy: `isExhausted(n)` means
there is no further claim; otherwise `delayAfterFailure(n)` is valid. Example:
max=3 -> attempt 1 abandoned -> retry, attempt 2 abandoned -> retry, attempt 3
abandoned -> DEAD. Java's completed-attempt wording maps to an abandoned attempt
being finalized by recovery, rather than by the crashed worker. The number is
reserved earlier at claim time; do not invoke exhaustion as a success/failure
verdict while the final allowed attempt is still running (it may succeed).

Recovery never revives COMPLETED/DEAD. Stale completion is rejected both after
lease expiration and after ownership changes. Leases cannot stop a paused worker
from resuming external side effects: at-least-once execution remains the guarantee.
Use a stable business idempotency key for external effects, independent of the
per-attempt claim token. Without provider deduplication or reconciliation, exactly
once email/payment effects cannot be promised.

### Idempotent submissions

Insert without overwriting an existing job. For keyed requests use
`ON CONFLICT (job_type, idempotency_key) WHERE idempotency_key IS NOT NULL DO NOTHING`.
On no inserted row, read the existing row in a subsequent statement under READ
COMMITTED. Compare canonical JSONB payload and retry-policy snapshot; if an explicit
schedule was supplied it must match scheduled_at. An omitted schedule on a repeated
key means accept the existing schedule. Return existing ID for a matching request,
otherwise a conflict. Do not silently replace payload, reset attempts, or restart
terminal jobs. Phase 2B implements this submission path with mocked tests; actual
concurrent inserts and ambiguous-commit behavior still need PostgreSQL integration
tests. Deleting a row releases its deduplication key, hence retention matters.

### Timestamp and duration boundaries

Store absolute times as timestamptz; configure JDBC/session handling in UTC.
Proposed persisted range is [2000-01-01 UTC, 2100-01-01 UTC), excluding infinity.
Delay snapshots preserve nanoseconds; PostgreSQL timestamps resolve microseconds.
Round retry/lease deadlines UP to the next microsecond, so positive sub-microsecond
backoff never becomes zero or earlier than requested. Calculate in checked Java
Instant/Duration arithmetic with the database time as base, validate AFTER rounding,
and reject invalid submissions before writing. Do not use floating-point seconds
or narrow an unrestricted Duration to a long nanosecond count. The 90-day snapshot
cap makes supported conversion bounded; validate before conversion.

If failure/recovery cannot represent its retry deadline within the supported
range, atomically finalize the attempt and mark the job DEAD with a safe
SCHEDULE_OUT_OF_RANGE code instead of wrapping, leaving PROCESSING stuck, or
silently retrying early. Infrastructure/clock failures roll back and halt dispatch
for operator review. Use one captured db_now for related writes; updated_at must
remain monotonic per row (reject/handle a backward database clock, never fabricate
lease validity). These timestamp policies require integration tests.

### Remaining risks and next real-database integration plan

- Review proposed 64-KiB payload, 90-day delay, timestamp horizon, lease defaults,
  single-project idempotency scope, safe error-code catalogue, and retention limits.
- Review an unprivileged runtime role versus migration owner and schema exposure.
  PUBLIC revocation is not a substitute for auditing inherited/default grants.
  No RLS policies are supplied; keep jobguard outside any Supabase Data API.
- SQL has only static review against official PostgreSQL constraints, timestamps,
  partial-index, and SELECT/locking documentation:
  https://www.postgresql.org/docs/17/ddl-constraints.html
  https://www.postgresql.org/docs/17/datatype-datetime.html
  https://www.postgresql.org/docs/17/indexes-partial.html
  https://www.postgresql.org/docs/17/sql-select.html
- Supabase integration is PLANNED and NOT CONNECTED. Free-plan limits, billing
  requirements and overage behavior now have dated Phase 2C public-documentation
  findings below; actual account status and no-card signup remain unverified.
  Do not create resources or connect before separate approval. If zero cost cannot
  be guaranteed for the actual setup, stop and offer safer options.
- Phase 2B implemented JDBC/mappings/submission/read boundaries only. A separately
  approved integration batch must decide the PostgreSQL driver/migration tooling,
  secure DataSource wiring and transaction manager, UTC session handling, target
  server version, isolated test environment, and least-privilege roles. Do not
  add those dependencies, connect, or execute the migration automatically.
- No schema constraint correction was required by static review. Only the migration
  header was updated to reflect that JDBC is present while driver/Flyway are absent.
  Due timestamps are explicitly set together on insert, avoiding the independent
  schedule/default pitfall. Attempt counts remain zero until future claiming;
  claim-token, running-attempt, and cross-table invariants remain future contracts.
- Raw-input 64-KiB validation is intentionally separate from PostgreSQL's canonical
  payload::text size check: canonical whitespace/numeric formatting can change
  the stored size. Real SQL may reject values accepted by Java validation; test
  both boundaries and define API error translation before exposing job endpoints.
- Worker loops and claim/finalization/recovery implementation remain in Phase 3;
  job REST endpoints remain in Phase 4. No new database operations for attempts
  are part of this batch.
- With separately authorized strictly zero-cost PostgreSQL access, execute the
  migration in an isolated empty test schema/database; test every invalid row,
  uniqueness/rollback/idempotency race, timestamp boundary, ownership invariant,
  competing claim, stale completion, and crash/recovery scenario as corresponding
  repository capabilities are introduced. H2 tests cannot verify PostgreSQL locks.
- Migration is unapplied and may be revised during review. Once deployed, treat
  versioned migrations as immutable and use forward corrective migrations. New
  schema creation should be transactional under future Flyway; no destructive
  automatic rollback is provided. Normal indexes are appropriate for empty tables.

## Phase 2C preparation — research and plan only

Verified public official sources on **2026-12-04 (Asia/Kolkata)**. No account or
billing dashboard was inspected, credentials connected, resource created, SQL
executed, dependency installed, test implemented, or Maven test rerun in this
planning batch. Existing working changes were preserved. At that time the latest
suite result was the Phase 2B run: 132 passed, 0 failures/errors/skips. The current
Phase 2D verification result is recorded below.

### Supabase feasibility and source register

| Official source (verified 2026-12-04) | Finding |
| --- | --- |
| [Pricing](https://supabase.com/pricing) | A real Free plan is $0/month: 500 MB database per project, two active projects, 5 GB egress plus 5 GB cached egress, and 1 GB file storage. This is a plan, not a dollar-credit trial. |
| [Billing overview](https://supabase.com/docs/guides/platform/billing-on-supabase) | Limits span organizations where the user is Owner/Admin; billing plan applies at organization level. A project in a paid organization is not a Free project. |
| [Billing FAQ](https://supabase.com/docs/guides/platform/billing-faq) | Free over-quota behavior is notification and service restrictions, not documented automatic upgrade. Other Owner/Admin members can affect project eligibility. Do not intentionally exceed limits. |
| [Cost controls](https://supabase.com/docs/guides/platform/cost-control) | Explicitly states users are not charged while using Free. The named Spend Cap is Pro-only and excludes compute and several add-ons. It is not a universal, account-wide zero-spend lock. |
| [Billing setup](https://supabase.com/docs/guides/platform/get-set-up-for-billing) | Explicitly requires a card for paid plans. It does NOT explicitly settle whether current Free-project signup requires a card; no-card signup is UNVERIFIED from the official sources reviewed. Do not infer it just from Free pricing or third-party listings. |
| [Subscription management](https://supabase.com/docs/guides/platform/manage-your-subscription) | Free subscription can run indefinitely; upgrades are immediate. Downgrading does not cancel usage charges already incurred while paid. Avoid previously paid organizations with liabilities. |
| [Project pausing](https://supabase.com/docs/guides/platform/free-project-pausing) | Low user-database activity over seven days can pause Free projects; restoration window is one year. This limits availability/retention, not a trial expiry. Do not buy Pro just to avoid pausing. |
| [Database/disk size](https://supabase.com/docs/guides/platform/database-size) | The 500-MB database quota is distinct from fixed 2-GB Free disk including WAL. Disk does not autoscale; 95% utilization can cause read-only mode, full disk can shut down PostgreSQL. Stay far below both; no upgrade recovery is authorized. |
| [Delete/pause](https://supabase.com/docs/guides/platform/delete-project) | Dashboard General settings offer pause for Free projects and permanent deletion. Stop tests and close connections first; export wanted data and obtain approval before deletion. Already-incurred paid usage is not erased. |

Decision: Supabase has a documented Free-plan no-charge rule and quota restrictions.
No separate configurable all-products/all-future-plan hard ₹0 limit was established.
Pro Spend Cap and budget alerts do not satisfy that requirement. A later manual
upgrade, paid-organization transfer, add-on purchase, prior paid liability, or
another administrator changing the plan can break the ₹0 assumptions. These are
not permission to activate anything. Payment-card requirements remain an explicit
open gate: obtain current official confirmation or inspect the signup flow without
submitting resource creation/payment details in a separately approved step. If a
card, paid plan, or uncertain charge is required, STOP. No account-specific or
perpetual guarantee is established by this research.

### Alternatives and recommendation

| Option | Verified cost/technical evidence | Recommendation |
| --- | --- | --- |
| Supabase Free PostgreSQL | Findings above; real PostgreSQL, limited availability; current no-card creation not officially confirmed here. | Conditional candidate. Keep blocked pending card/account/plan confirmation and approval. |
| Neon Free project used temporarily for tests | [Official pricing](https://neon.com/pricing): $0, no time limit, no credit card required; 100 projects, 100 CU-hours/project/month, 1 GB storage/project. [Free limits FAQ](https://neon.com/faqs/free-plan-limits-and-quotas): no Free-plan overage billing; compute/network exhaustion suspends service, storage growth is blocked. Network allowance is 5 GB/project/month; account storage cap 20 GB; scale-to-zero after five idle minutes. | Strongest documented no-card candidate for a separately approved, dedicated short-lived test environment. Use one project and tiny fixtures, not the maximum quotas. |
| Already-provided university/owner-managed PostgreSQL | No new service purchase or local installation needed IF access is already explicitly provided free with permission for isolated tests. No such server/access was established. | Conditional alternative; verify ownership, terms, privacy, and availability first. |
| Local PGlite/socket | [Official socket docs](https://pglite.dev/docs/pglite-socket): single-connection engine with multiplexed clients; explicitly differs from normal PostgreSQL concurrency. Would require separately approved package/runtime setup. | Not suitable proof for competing transactions, locks, or JDBC/driver behavior. Do not substitute it for this suite. |
| Continue current mocks | No hosted usage and no new installation. | Safest fallback until a no-charge real PostgreSQL path is confirmed; cannot complete real-database verification. |

Neon recommendation applies only to an unchanged Free PostgreSQL plan without
payment details, upgrades, paid add-ons, or extra products. [Neon plans](https://neon.com/docs/introduction/plans)
also allows separately purchased AI credits even on Free: Free account is not a
blanket authorization for all products. Do not enable that. No paid trial or
credit-funded service is recommended. Provider terms can change; recheck at the
moment of provisioning. Account/billing state has not been verified for either
provider. If these conditions cannot be established, stop and retain mocks.

After separate approval and only for a disposable environment, teardown means
close clients, export needed synthetic evidence, and manually delete the test
project via the provider's project settings. [Neon project management](https://neon.com/docs/manage/projects)
describes project creation/deletion. Do not delete an existing/shared project or
automate a paid upgrade to restore paused/quota-restricted service. No teardown
or provisioning has been performed here.

### Historical Phase 2C proposal (superseded by Phase 2D below)

- Keep all existing unit tests and default application database-disabled.
- Add only the PostgreSQL JDBC driver, preferably test-scoped within an explicit
  `postgres-it` Maven profile. Resolve its version from existing Boot management
  during implementation; do not invent a version or upgrade unrelated dependencies.
- Use existing JUnit/Spring JDBC/Spring Test/AssertJ. Proposed Failsafe execution of
  `*IT` classes in that opt-in profile; no Testcontainers, Docker, H2, JPA, Flyway,
  cloud CLI, or extra scheduling/framework dependency is necessary for initial tests.
  Maven plugin configuration/additions need approval when implementing.
- Planned classes under `src/test/java/com/jobguard/job/persistence/`:
  `PostgresMigrationIT`, `JdbcJobRepositoryIT`, `IdempotentSubmissionIT`,
  `JdbcOuterTransactionIT`, with a small shared approved-target fixture.
- Planned command only: `./mvnw -Ppostgres-it verify`. Profile is NOT present today.
  Plain `./mvnw test` must never contact PostgreSQL. The original fail-on-missing
  proposal is superseded by the explicit Phase 2D requirement: missing settings or
  authorization SKIP with a clear reason before connection. A skip never proves
  database correctness; supplied unsafe settings must fail closed.
- Test-only explicit DataSource wiring uses the SAME DataSource and existing
  JdbcTransactionManager/NamedParameterJdbcTemplate configuration as the repository.
  Existing DataSourceAutoConfiguration exclusion means a JDBC URL alone will not
  configure it. Do not remove the safe defaults or add a live production profile.
- Initial migration execution can use existing Spring JDBC ScriptUtils inside a
  controlled transaction. This validates V1 SQL, not Flyway integration/history.
  Any later Flyway adoption is a separate decision.
- V1 hard-codes CREATE SCHEMA jobguard and repository SQL is schema-qualified. Use a
  separately approved, dedicated empty test database/project with a dedicated test
  principal; fail if jobguard already exists. No automatic CREATE DATABASE, project
  creation, DROP SCHEMA, clean/reset, or connection to application/customer data.
  Repeated runs require an approved reset of this disposable target, not a guessed
  production URL. Do not replace schema names and claim the original V1 ran.
- Schema-owner/test setup needs appropriate CREATE privileges; repository tests
  should also run as a restricted runtime role with only needed USAGE/SELECT/INSERT.
  Role provisioning, grants and cleanup need separate review/approval. No Supabase
  anon/service-role API key is needed for JDBC; database credentials are different.
- Use isolated synthetic IDs/keys and very small fixtures. Delete only owned fixture
  rows (attempts before jobs), close connections/executors in finally blocks, and
  avoid global TRUNCATE/CASCADE. Separate sessions commit, so one test-level rollback
  cannot clean concurrency fixtures. No default @Transactional wrapping that hides
  commit/visibility or uses unspecified outer isolation.

### Integration-test matrix and success criteria

1. **Migration:** execute exact V1 in the approved empty target; inspect schema,
   columns, PK/FK/CHECK/partial unique indexes, PUBLIC grants, server version, and
   rollback of deliberately failed transactional DDL. Do not assume migration-owner
   privileges represent runtime access. No application code generates extra schema.
2. **Mappings:** actual pgJDBC round trips for UUID; JSONB object key reordering and
   numeric equivalence (1 vs 1.0); significant array ordering, Unicode and invalid
   JSONB inputs; exact bigint retry snapshots; timestamptz UTC/non-UTC offsets,
   NULL fields, microsecond ceiling, upper/lower timestamp bounds, and payload size.
3. **Submission/read:** committed PENDING job has zero attempts/no ownership,
   schedule=next_attempt_at, full immutable retry snapshot; read from a DIFFERENT
   connection by UUID and type/key; missing returns empty; unkeyed requests yield
   two distinct durable rows. Verify no job_attempts are created on submission.
4. **Same key, matching:** two threads/independent transactions, same input/key,
   winner held uncommitted. Confirm contender actually waits at the database using
   bounded observation available to the test principal, not sleeps/latches alone.
   Commit winner; both return its ID, exactly one row, no overwrite/25P02 error.
5. **Same key, mismatch:** repeat with different payload, each policy field, and
   explicit normalized schedule. Loser raises business conflict; winner is intact.
   Omitted schedule accepts original; same key/different job type is independent.
6. **Winner rollback:** hold first insert open, let contender reach insert, roll
   back winner. Contender inserts/commits its own row; rolled-back UUID is absent.
   Validate separate SELECT visibility after DO NOTHING when winner commits; do
   not mask the race with a single-threaded or same-connection test.
7. **Constraints:** use controlled direct parameterized SQL to bypass Java checks;
   test invalid states/counts/policy/ownership/times/payload/FK, duplicate attempt
   number/token and two RUNNING attempts. Roll back each negative case in its own
   transaction. Cross-table/history invariants not encoded in V1 are repository
   contracts, not asserted as database-enforced guarantees.
8. **Outer transaction:** explicit writable READ COMMITTED owner writes an unrelated
   job row, catches a repository business conflict, then commits. Observer confirms
   unrelated row survives. Matching/new submission must not commit outer work early;
   outer rollback removes newly inserted jobs. Uncaught conflict rolls back owner.
9. **SQL failure:** real non-arbitrated constraint failure marks shared work for
   rollback; observer confirms no partial rows. Verify PostgreSQL aborted-state
   behavior and mandatory rollback; no catch-error-then-SELECT recovery in that
   same failed transaction. Test incompatible/default isolation and read-only owner.

Use two independent worker-thread connections plus one observer, bounded futures,
SQL statement/lock/connect timeouts, and guaranteed cleanup; cap at four connections.
Serialize suites sharing the fixed schema. No load tests or deliberate quota tests.
Record server/driver versions, endpoint mode, session isolation/time zone and exact
counts in CODEX only after execution. Transport-level ambiguous-commit/fault injection
and actual worker recovery remain future reliability tests, not proven here.

### Credentials, connectivity, and remaining architecture gates

- Future private settings: approved host/database, username, password separately
  from URL, TLS trust material, opt-in flag, and expected disposable-target identity.
  Use environment/ignored private file outside Git; no secrets in chat, command
  arguments, committed YAML, Maven reports, exception dumps, or SQL debug logs.
  Fail fast on missing values; no fallback to a default/live database. A .env file
  is not automatically loaded by Spring Boot. Rotate test credentials after use.
- TLS must verify host/certificate (`sslmode=verify-full` with appropriate CA trust).
  Keep sessions in UTC. Confirm outbound connectivity only AFTER connection approval.
- [Supabase connection guide](https://supabase.com/docs/guides/database/connecting-to-postgres):
  Free direct connections are IPv6; shared session pooler supports IPv4 and prepared
  statements. Prefer direct, or session mode if IPv4-only. Do not buy the IPv4 add-on.
  Shared transaction pooling has prepared-statement/session-state caveats; it is not
  the initial concurrency-test target. Supabase-specific mode behavior requires an
  additional run even if generic PostgreSQL tests later pass on Neon.
- No automatic real DataSource, migration runner, PostgreSQL driver, or IT profile
  exists yet. Need target approval, verified no-charge/no-card account state, safe
  schema/reset ownership and privileges, TLS/endpoint/version choice, approved
  dependency/profile changes, and explicit migration/connection authorization.
- Current status categories: lifecycle/retry are tested as plain Java; local HTTP
  startup is tested without a database; repository result/binding branches use
  mocks; Spring transaction propagation uses the real manager on mocked connections;
  migration/constraints/driver/locks/concurrent visibility remain PostgreSQL-untested.
- Phase 2C is PREPARED ONLY. No new test result is claimed for this task. No account,
  project, database, schema, DataSource connection, paid service, deployment, or
  billing activation was created. Next action requires user review and approval.


## Phase 2D — opt-in PostgreSQL integration harness

Implemented on **2026-12-04 (Asia/Kolkata)**. No PostgreSQL connection, migration
execution, database/project creation, staging, commit, push, deployment, billing
activation, or system installation was performed. Existing Phase 2A/2B working
changes and all production Java/configuration/migration files were preserved.

### Build and isolation

- `postgres-it` is an explicit Maven profile with no automatic activation. It adds
  only test-scoped `org.postgresql:postgresql`, version **42.7.11** from the existing
  Spring Boot 3.5.16 dependency management. Failsafe **3.5.6** is likewise managed;
  no existing dependency versions changed. Existing JUnit, Spring JDBC, HikariCP,
  AssertJ and ScriptUtils are reused. No Flyway, JPA, H2 or Testcontainers added.
- Ordinary Surefire explicitly excludes `*IT.java`; Failsafe selects
  `PostgresPersistenceIT` only within the profile. Failsafe alone supplies the
  profile-active system property. Even a profile-enabled `test-compile` does not
  run tests or instantiate the fixture. Normal application auto-configuration
  remains unchanged: no DataSource/repository and SQL initialization disabled.
- The fixture evaluates its pure configuration gate before creating a pool or
  loading a driver. Missing/blank required variables or absent affirmative consent
  SKIP with variable names/reason only. Invalid supplied target or trust settings
  fail closed without echoing values. Skipped tests are not successful PostgreSQL
  verification.
- One four-connection Hikari pool, zero minimum idle connections, bounded connection,
  socket, statement, lock and idle-transaction timeouts; UTC sessions pinned to
  `pg_catalog` search_path to prevent shadowing by server defaults. Tests run
  sequentially; only explicit race contenders run on another thread/connection.
  Concurrency tests await observable PostgreSQL lock blocking, not arbitrary sleeps;
  activity snapshots are cleared between bounded polling attempts.
- Driver forces `sslmode=verify-full` (certificate AND hostname verification) and
  disables GSS negotiation in favor of TLS. URL accepts one approved host/database
  and no query options except optional `sslmode=verify-full`; embedded credentials,
  alternative TLS factories and arbitrary connection options are rejected. Optional
  CA certificate path must be readable; otherwise pgJDBC's standard root trust
  configuration must already be valid. No trust-all fallback.
- Failsafe-only Logback configuration and driver logging suppression avoid printing
  connection details. Lifecycle/test failures replace raw JDBC/Spring error messages
  with error class/SQLSTATE and no cause. Settings stringify as redacted. Debug
  output, environment dumps, payload/credential logging and Maven `-X` must be avoided.

### Safety and cleanup contract

- This initial implementation deliberately requires a **dedicated, empty database**,
  not an application database or a shared provider default schema. The approved
  database name must match `jobguard_it_[a-z0-9_]{8,48}`. Host/database must exactly
  match the declared target; current database/user must match the approved identity.
- Before V1, read-only catalog preflight requires the connected role to be the
  database owner and NOT a superuser, no existing `jobguard` schema, no other user
  schemas, no public relations/functions/types or large objects, no other active
  client sessions in the database, plus server-confirmed TLS.
  Unknown identity, permissions or nonempty catalog state refuse execution.
  The fixture then executes the exact V1 via ScriptUtils in that same transaction;
  setup rolls back on error. This path is implemented but has NEVER run.
- Provisioning and exclusive use of this disposable target must be separately
  approved/established; the harness cannot prove provider billing state or prevent
  another authorized client connecting. Ordinary Supabase `postgres` and Neon
  `neondb` defaults are intentionally rejected. Provider permissions/catalog defaults
  might also fail the checks: investigate safely rather than weakening them blindly.
- Cleanup requires both returned job UUIDs and the unique per-run job type,
  joining through jobs when deleting attempts, then deleting jobs in one transaction.
  Fake missing UUIDs are not registered for cleanup. No DROP, TRUNCATE, schema
  replacement or reset.
  Schema/tables remain after completion (and possibly rows after interrupted cleanup).
  Another run will refuse that schema; a new empty target or a separately reviewed
  manual reset is required. Never automate an existing schema reset as a workaround.

### Implemented integration scenarios — NOT executed

- Exact V1 execution, expected tables/partial indexes and PUBLIC schema ACL check.
- UUID, JSONB numeric/order equality, timestamp microsecond rounding, PENDING/zero
  attempts, retry-policy snapshots and submission/read/missing lookups.
- Unkeyed independent jobs; matching keys; conflicts for payload, attempts, initial
  delay, multiplier, cap and explicit schedule.
- Separate-connection same-key winner commit races for equal requests and conflicting
  payload/policy/schedule; winner rollback permitting the contender to insert.
- Spring REQUIRED transaction participation: caught business conflict preserves
  unrelated outer work, explicit outer rollback removes inserts, real SQL error
  marks rollback-only and rolls back unrelated work.
- SQL bypass checks for invalid state/count/policy/ownership/timestamps/payload;
  attempt foreign key, positive number, duplicate number, token reuse and one-running
  uniqueness. These are representative constraints, not exhaustive boundary coverage.
- `PostgresItSettingsTests` and `PostgresItPreflightTests` execute only pure local
  validation with synthetic inputs. They do NOT validate the catalog query, TLS
  handshake, SQL syntax, constraints, driver mappings, locking or isolation.

### Future safe execution — instructions only, NOT permission

1. Obtain separate approval for the specific connection and V1/fixture SQL execution.
   Reverify current official free-plan terms and actual account restrictions before
   approving any target. Supabase remains the PLANNED primary database; Neon Free
   is an OPTIONAL disposable test target. Neither is connected. No automatic paid
   upgrades, payment entry, billing activation or provisioning; stop if strict ₹0
   operation cannot be guaranteed. Budget alerts are not spending caps.
2. Establish an exclusively used empty test database and non-superuser owner meeting
   the preflight contract, trusted server CA, expected host and server version
   (V1 assumes PostgreSQL 14+). The harness creates no database/role/cloud resource.
   Confirm provider connection mode supports transactions, session settings and
   separate connections; initial runs should avoid transaction-mode pooling.
3. Supply required environment variables privately using a secret manager or local
   untracked configuration: `JOBGUARD_IT_JDBC_URL`, `JOBGUARD_IT_DB_USERNAME`,
   `JOBGUARD_IT_DB_PASSWORD`, `JOBGUARD_IT_AUTHORIZED`,
   `JOBGUARD_IT_DISPOSABLE_CONFIRMED`, `JOBGUARD_IT_EXPECTED_DATABASE`,
   `JOBGUARD_IT_EXPECTED_HOST`. Both consent variables require the exact affirmative
   boolean spelling recognized by the validator, after approval. Optional:
   `JOBGUARD_IT_SSL_ROOT_CERT`. Never put values in chat, tracked YAML, shell command
   arguments/history, Maven properties or test reports. No fallback credentials.
4. Only after approval and validation, run `./mvnw -Ppostgres-it verify`. This command
   WOULD connect and execute V1 after preflight; it has NOT been run in Phase 2D.
   Inspect Failsafe results: missing-setting skips do not count as DB verification.
   Retain safe test summaries only; review remaining disposable objects separately.

### Actual verification and remaining blockers

- Initial Phase 2D `./mvnw test`: **154 tests, 0 failures, 0 errors, 0 skipped;
  BUILD SUCCESS**. Superseded by the focused-review result below.
  This includes the existing 132 tests, 19 local settings validations and 3 local
  preflight validations. Application startup/HTTP tests passed with no DataSource
  or repository. `PostgresPersistenceIT` was excluded, not executed or reported passed.
- `./mvnw -Ppostgres-it -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**;
  opt-in sources and managed driver resolve/compile only. No test execution.
- `./mvnw -Ppostgres-it help:effective-pom` (output directed to a temporary file):
  **BUILD SUCCESS**. XML inspection confirmed managed versions, Failsafe goals,
  default Surefire exclusions, no automatic profile activation, and no global
  PostgreSQL driver/Failsafe declaration. No integration tests were invoked.
- No database was contacted and no migration was executed by these commands. Normal
  tests cannot construct the integration fixture; profile compilation does not run it.
- Real PostgreSQL verification remains entirely pending, including preflight catalog
  permissions/query, TLS trust/hostname behavior, migration/ACLs/constraint SQL,
  JDBC mappings/JSONB canonicalization, unique arbitration, race commit/rollback,
  cleanup and actual Spring transaction behavior against the server. No PostgreSQL
  correctness claim is made. More boundary coverage can follow the first safe run.
- Next milestone: review this dormant harness, then separately approve a verified
  strictly zero-cost disposable target and first real PostgreSQL run. No workers,
  payments, REST job APIs or production DataSource wiring are implemented here.

Final review: Git root remains `/Users/divvyas/jobguard`; nothing is staged.
`git diff --check` and whitespace checks of new files passed. Credential-signature
scan and manual configuration/error-path review found no introduced credentials.
SHA-256 comparison with the task-start snapshot confirmed only `pom.xml` and
`CODEX.md` changed among pre-existing files; no baseline files were deleted. Six
new test/resource files were added. Earlier uncommitted Phase 2A/2B changes remain
pending and preserved; the working tree is intentionally not clean.


## Phase 2D focused safety review — 2026-12-04

Scope: local static review and normal Maven tests only; no PostgreSQL integration
execution, network database connection, migration, external-service contact,
provisioning, billing change, staging, commit or push. No production code, POM,
migration or dependency versions changed in this follow-up.

### Findings and targeted corrections

- **Medium, cleanup provenance:** returned UUIDs alone were tracked, including an
  intentionally absent UUID used by a foreign-key negative case. Repository submit
  can also return an existing row for a matching key. Add an unguessable per-run
  job type to all fixtures/lookups and require BOTH that type and tracked UUIDs in
  cleanup SQL, including attempt deletion via the parent job. Do not register the
  nonexistent FK fixture ID. This reduces accidental collision/deletion risk;
  it is not protection against another malicious database owner. Exclusive disposable
  access remains mandatory. Both cleanup statements remain transactional and bound.
- **Medium, preflight coverage:** empty user schemas did not detect active external
  clients or existing large-object data. Read-only catalog preflight now refuses
  either. Local pure snapshot tests cover both refusals. These catalog queries have
  NOT executed against PostgreSQL and provider permissions remain unverified.
- **Medium, assertion ambiguity:** duplicate attempt number could fail on the
  one-running index instead. First test the running index, then complete the first
  attempt before testing duplicate numbering with a fresh token. The cases now
  isolate those two invariants. The SQL still has NOT been executed.
- **Low, search path:** pin integration sessions to `pg_catalog` so customized server
  search paths cannot shadow catalog metadata/functions or built-in types. All
  application table references remain explicitly schema-qualified.
- **Low, redaction regression gap:** add two database-free tests covering test/setup/
  cleanup/shutdown exception handlers, nested SQL failures, suppressed detail removal,
  malformed SQLSTATE suppression and the safe missing-authorization skip message.
  They exercise only the static nested exception handler, never instantiate the
  integration fixture or create a DataSource.

### Confirmed safeguards and limitations

- Local POM inspection: Surefire excludes `*IT.java`; Failsafe only exists in the
  explicitly selected profile with no activation rule. No repository Maven config
  automatically enables it. Ordinary test/package/verify lifecycle builds without
  that profile do not invoke the database tests. Missing environment settings or
  nonaffirmative consent skip before pool creation, even if the profile is selected.
- URL target/TLS checks occur locally. Invalid credentials can only be authenticated
  by a real server in a future authorized run; authentication/TLS failure prevents
  reaching preflight or V1. No local check proves a password valid or a CA trusted.
- Ownership compares `pg_database.datdba` to the current role OID, requires the exact
  declared current database/user and rejects `rolsuper`. Metadata query/permission
  failure stops setup. Existing application schema, user catalog objects, large
  objects or other client sessions cause refusal; V1 uses CREATE SCHEMA without
  IF NOT EXISTS, so an intervening same-schema creation cannot be silently adopted.
- These checks cannot certify that arbitrary user-supplied target declarations are
  truthful, prevent later clients connecting, or establish billing guarantees. They
  are safety barriers, not proof of perpetual exclusivity. Verify the approved host,
  database identity, non-superuser role and exclusive use separately before running.
- No DROP/TRUNCATE/reset is present. Preflight and V1 share the setup transaction;
  errors request rollback. Cleanup is scoped to this run's data; an interrupted
  test can leave fixture data/schema behind. Retain it rather than reset blindly.
- Race contenders run in a separate executor thread with Spring thread-bound
  transactions, while the winner holds its connection. PostgreSQL blocking PID
  observation is required before commit/rollback. Four-connection pool, connection/
  query/socket/lock bounds, Future waits, executor shutdown waits and JUnit timeouts
  remain in place. Real blocking and cleanup behavior have not been observed yet.
- Profile logging is disabled and exception causes are withheld. Normal logging or
  externally overridden JVM/Maven debug configuration must not be treated as safe
  for secrets; never use debug/environment dumps with real credentials. No real
  secret values were read, printed or added during this review.
- Integration coverage remains representative: named-index checks alone do not
  establish every index predicate; full payload-size/numeric/timestamp boundaries,
  all attempt outcome/failure checks, default/inherited role privileges and provider
  pooling behavior still need future real PostgreSQL coverage. Worker ownership/
  lease recovery is outside this batch and is not integration-tested here.

### Actual verification, readiness and reruns

- Normal `./mvnw test`: **157 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
  Existing 154 plus one pure preflight test and two pure redaction tests. The real
  `PostgresPersistenceIT` was excluded. Its changed sources compiled with the suite;
  none of its setup, migration, SQL scenarios or cleanup executed. Application
  startup remains database-free. Final whitespace/preservation checks are recorded
  in the task report; no database correctness is claimed.
- Ready for review as a dormant harness; NOT certified by a real PostgreSQL run.
  Default unit tests can be rerun normally. A later authorized IT run leaves the
  schema intentionally intact; rerunning against it MUST fail preflight. Use a new
  independently approved empty disposable database, or separately review/approve a
  manual reset of the prior disposable target. This harness will never perform it.
- Before the first real run: review these changes; independently verify current ₹0
  terms/account state and approve the exact disposable target, connection and SQL;
  establish an empty exclusively used PostgreSQL 14+ database with the required
  matching owner role, permissions and trusted TLS endpoint; configure private
  environment settings described above; verify direct/session connection behavior.
  Supabase remains planned primary and Neon Free only an optional test target.
  No such resource, credentials, connection or run is authorized by this review.

Focused-review final checks: task-start SHA-256 comparison confirmed only the
three existing harness/helper files and CODEX.md changed, plus the new redaction
test class. All other existing working files (including POM and V1) are unchanged.
`git diff --check`, new-file whitespace review, credential-signature checks and
static opt-in profile checks passed. Fresh Surefire XML totals confirm 157/0/0/0;
no PostgreSQL IT report or PostgreSQL JDBC URL appeared in the normal test results.
Nothing is staged; all earlier pending work remains preserved.


## Managed PostgreSQL compatibility assessment — 2026-12-04

Official public documentation reviewed on **2026-12-04 (Asia/Kolkata)**. This is
research plus local repository inspection, not an account, catalog, role, CA or
connection verification. No dashboard login, account/resource creation, database
connection, migration or IT execution occurred. Only CODEX.md changes in this task;
all implementation and pending work are preserved. Recommendations below require
separate approval and implementation review; existing safety checks remain intact.

### Official source register

| Source, accessed 2026-12-04 | Verified documentation finding |
| --- | --- |
| [Supabase protected schemas](https://supabase.com/changelog/34270-restricting-access-on-auth-storage-and-realtime-schemas-on-april-21-2025) | Auth, Storage and Realtime depend on provider-owned schemas; restricted operations must not be used to remove them. |
| [Supabase roles](https://supabase.com/docs/guides/database/postgres/roles), [superuser restrictions](https://supabase.com/docs/guides/database/postgres/roles-superuser) | The default postgres role has administrative privileges but not PostgreSQL superuser access. Custom service roles are supported. The database owner OID still needs inspection; an admin role name is not ownership proof. |
| [Supabase connections](https://supabase.com/docs/guides/database/connecting-to-postgres) | Default database is postgres. Free direct access uses IPv6; shared session pooling supports IPv4 and uses role/project-qualified usernames. Certificate/hostname verification is supported with an appropriate root certificate and verify-full. Transaction pooling has session-state limitations. |
| [Supabase pool/connection limits](https://supabase.com/docs/guides/database/connecting-to-postgres/pooling-and-limits) | Auth, Storage, PostgREST and the health checker hold their own connections. |
| [Supabase additional databases](https://supabase.com/kb/troubleshooting/manually-created-databases-are-not-visible-in-the-supabase-dashboard-4415aa) | Additional manually created databases are technically possible via external PostgreSQL tools, but lack Dashboard and integrated-service support. Their actual owner/template/catalog state is not established by this guide. |
| [Neon databases](https://neon.com/docs/manage/databases) | neondb is the default, owned by its default role; additional named databases and owner selection are supported. Databases start with public. Child branches copy parent databases, so a branch is not automatically empty. |
| [Neon roles](https://neon.com/docs/manage/roles) | True PostgreSQL superuser login is unavailable. Console/API/default roles receive neon_superuser membership with broad privileges; SQL-created roles do not automatically receive that membership and can receive selected privileges. |
| [Neon secure connections](https://neon.com/docs/connect/connect-securely) | TLS terminates at the Neon proxy, including direct connections. pg_stat_ssl reports false at the backend. Client-side verify-full remains supported; this backend result does not establish insecure client transport. |
| [Neon pooling](https://neon.com/docs/connect/connection-pooling) | Pooled endpoints use transaction mode; direct connections are recommended for migrations and session state. Neon sessions consume connection slots, but this does not prove which database or backend_type those sessions use. |
| [pgJDBC TLS](https://jdbc.postgresql.org/documentation/ssl/) | verify-full validates the server certificate and hostname. Do not replace it with a nonvalidating factory or rely on an unverified require-mode connection. |
| [PostgreSQL schema isolation](https://www.postgresql.org/docs/current/ddl-schemas.html) | Schema access depends on privileges; schemas are not rigidly separated like databases. Search-path entries trust roles able to create objects there. |
| [Neon pricing](https://neon.com/pricing), [Free limits](https://neon.com/faqs/free-plan-limits-and-quotas) | Free advertises no card/time limit: 100 projects, 100 CU-hours/project/month, 1 GB/project, 5 GB network/project/month; Free overages restrict/suspend rather than bill. This is not authorization to upgrade or use paid add-ons. |
| [Supabase cost control](https://supabase.com/docs/guides/platform/cost-control), [billing FAQ](https://supabase.com/docs/guides/platform/billing-faq) | Free usage is not charged; organizations determine plan and two active Free projects are allowed subject to member eligibility. Actual account/plan/card state is unverified. Pro Spend Cap is not a universal zero-cost restriction. |

### Existing preflight versus providers

| Current rule | Supabase Free | Neon Free |
| --- | --- | --- |
| Database name must match jobguard_it_[a-z0-9_]{8,48} | Default postgres is rejected locally, before connection. | Default neondb is rejected locally. A separately named database could satisfy this rule. |
| Exact current_user equals JDBC username | Direct custom-role login is the candidate. Shared pooler login includes a project-routing suffix, so literal comparison to the underlying role will not match; do not trim suffixes heuristically. | Normal direct SQL-role login is a candidate; identity still unverified. |
| Current role OID is database owner, rolsuper false | Admin status does not prove owner equality; provider default ownership may fail. A newly created database with a designated ordinary owner is conditional. Never change ownership of the provider primary database as a workaround. | A chosen database owner can fit and need not be a real superuser. Default/admin role can still be dangerously broad despite rolsuper false. Prefer an SQL-created scoped owner. |
| No other user schemas or public objects | Standard primary database fails because provider schemas already exist. Public extensions can also fail the object check; do not remove them. Extra standalone database contents are unknown. | Documentation does not guarantee every new database has only an empty public schema. Any installed extension/schema/public objects can block; actual inventory is pending. Do not invent a mandatory Neon schema list. |
| No other client backend in this database | Provider services make the primary database unsuitable for a zero-other-clients assumption. The query is database-scoped, so sessions in other databases alone do not fail it. | Provider monitoring or an open SQL editor may cause refusal. No official promise of zero client backends in the chosen database was established; actual state is unknown. |
| pg_stat_ssl.ssl must be true | Plausible over direct native TLS; not proven for the chosen endpoint. A pooler backend value cannot certify the client-to-pooler connection. | Documented incompatibility: proxy termination makes this false even for verified client TLS. The unchanged harness cannot pass. |
| No jobguard schema or large objects | Retain refusal on either provider; never reuse an existing application namespace. | Same refusal must remain. |

Conclusions are code/documentation inferences, not observed SQL results. No provider
is approved as ready to run unchanged on its default database. In particular, the
previous conditional Neon recommendation does NOT mean the present TLS preflight
can pass there. A copied provider URL with embedded credentials, require mode or
extra channel-binding query parameters is also rejected by our strict parser;
use a separately reviewed pgJDBC configuration, not arbitrary URL-option bypasses.

V1 only needs a fresh schema and ordinary DDL privileges; it has no extension,
OS or true-superuser requirement. The migration role needs CREATE on its approved
database and ownership/creation rights for the new schema/tables/indexes/revocations.
The repository role needs corresponding DML access. Whether a particular provider
role has those privileges and whether default grants/event triggers interfere is
still unverified. Fixed jobguard-qualified SQL prevents search_path alone from
redirecting this migration/repository to an arbitrary test namespace.

### Recommended first approach and alternatives

**Prefer A's database-level isolation model.** Conditional first target: a dedicated
Neon Free test-only project with a separately named empty database and a narrowly
privileged SQL-created owner, direct endpoint, four-connection bound and unchanged
V1. This requires a reviewed TLS-preflight correction BEFORE any proposed run.
Retain the empty-database, owner, no-other-clients and no-existing-jobguard checks;
if provider catalogs/sessions violate them, stop and assess rather than bypass.
No data-bearing production branch clones or customer/application databases.

The Neon choice is based on explicit no-card Free terms plus database/role controls,
not a guarantee about the user's account. Confirm unchanged Free status, no paid
add-ons, no upgrade/payment activation and remaining quotas before later approval.
No immutable all-future-plan spending lock is established. Budget alerts are not
caps; if strict zero cost cannot be established for the real setup, stop.

An additional standalone database inside a separately approved disposable Supabase
Free project is another A candidate that MAY fit the unchanged harness through a
direct TLS endpoint. The official guide permits this architecture, but its owner,
clean template, provider sessions and IPv6 reachability are unverified. It tests
plain JDBC/PostgreSQL, not Supabase integrated services. No-card setup remains an
open requirement from the earlier cost review; do not buy IPv4/branching/add-ons.
Supabase remains the PLANNED primary application database.

C fallback: already-provided, explicitly free university/owner-managed PostgreSQL
with an approved empty owned database and trusted direct TLS, if such access exists.
None was established. Current local unit/mocked tests remain the guaranteed no-new-
resource fallback; they cannot verify PostgreSQL locks, constraints or transactions.
Do not substitute H2 or a single-connection emulator for concurrent PostgreSQL tests.

### B contingency — schema isolation is a separate design, not approved yet

Do not default to relaxing global checks in a live application database. If A cannot
satisfy provider catalogs/session requirements, a reviewed schema-scoped harness
would still require a **dedicated disposable test-only project/database**, plus:

1. Pin approved host/database and exact fixed jobguard namespace; refuse it if it
   already exists. Use catalog OIDs and explicit expected role identities, not name
   prefixes alone or URL/project-name assumptions. Recognize provider-owned objects
   outside the target using a reviewed ownership/extension inventory; unknown state
   fails closed. Never mutate provider namespaces or unrelated application objects.
2. Use an ordinary non-superuser migration owner with only the required bootstrap
   authority, and a separate restricted DML test role. Verify schema/table ownership,
   default ACLs, PUBLIC privileges and effective memberships, including provider
   administrator, bypass-RLS and all-data roles. Database ownership need not be
   required for a schema owner; privilege isolation replaces that check explicitly.
   Keep the namespace out of any browser/Data API exposure. Validate role rights
   rather than granting global monitoring/admin membership for convenience.
3. Execute the original V1 transactionally as the bootstrap owner in the fresh
   fixed namespace, then give the test role only required schema USAGE/table DML
   via separately reviewed bootstrap grants. Preserve pg_catalog search_path and
   qualified application SQL. Separate migration and test DataSources would require
   fixture refactoring. Do not claim that string-replacing schema names validates
   the exact V1. Per-run random schemas need explicit migration/repository design.
4. Provider sessions outside the namespace are not proof of unsafe schema contents,
   but any revised rule must rely on exclusive test-role/namespace ownership and
   grants, approved target identity and serialized setup, not spoofable application
   names or a blanket ignore list. Do not kill provider sessions. Multiple execution
   threads remain separate real connections with bounded lock/statement timeouts.
5. Cleanup keeps run-type AND returned-UUID filters and the attempt-to-job join,
   through the restricted test role. On failure, preserve leftover objects instead
   of DROP/TRUNCATE/reset. Fixed jobguard remains after a run; use a fresh disposable
   database for reruns, or a separate explicitly approved manual reset. Never adopt
   an existing namespace or run concurrent suites there.

This can aim for equivalent protection against writes to unrelated data, but schema
isolation is not an equivalent resource/administrative boundary to a database.
It needs its own permissions and failure-path tests; equivalence is NOT established.

### Required code changes — identified only, NOT implemented

- For Neon: introduce an explicit, validated provider/transport contract. Establish
  TLS on the client using the pinned pgJDBC driver, immutable verify-full/trusted
  CA settings and no custom nonvalidating overrides; successful connection under
  those settings is the driver-enforced certificate/hostname check. Treat backend
  pg_stat_ssl as hop-specific diagnostic information for this documented proxy case,
  not an authorization bypass triggered automatically by a false result. Keep native
  direct-TLS behavior fail closed. A proxy transport check does not prove backend
  hop encryption; acceptance of the provider trust boundary requires explicit review.
- Add database-free configuration/refusal tests plus a separately approved future
  real TLS-negative test plan for wrong CA/hostname before allowing this path.
  No trust-all factory, require-only fallback or arbitrary ignore-TLS flag.
- Add effective-privilege/membership checks so a provider administrator role is not
  accepted merely because rolsuper is false. For pooler support, separately pin the
  expected database role versus routing login and validate the endpoint mode; do
  not infer identity by dropping part of the username. Initial target remains direct.
- If approved, add a read-only assessment mode which NEVER automatically proceeds
  to V1. Current fixture immediately migrates after preflight; connection approval
  alone must not be used to run it. V1 execution needs its own explicit authorization.
- B would additionally require schema-scoped metadata/ACL checks, bootstrap/test-role
  separation, revised fixture ownership tests and secure provider-inventory handling.
  No change to V1, production repository schema qualification, dependencies or
  preflight rules was made in this research task.

First database execution remains BLOCKED pending these decisions, explicit target/
connection/SQL approval, verified strict ₹0 conditions, empty isolated target,
role/grant/catalog inspection, CA and host verification, direct/session endpoint
choice and PostgreSQL version support. Provider schema/session presence, actual
ownership and privileges, certificate trust, startup options and real race/rollback
behavior have not been observed. Review this plan before implementing changes.

Verification for THIS documentation/research task: `./mvnw test` completed with
**157 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**. Fresh Surefire XML
contains no PostgreSQL IT result. No integration fixture, database connection or
SQL execution was invoked; existing application startup remains database-free.
Test log: `/private/tmp/jobguard-provider-compat-tests.log`.
Task-start SHA-256 comparison confirms only CODEX.md changed, no files were added
or deleted and all prior working changes were preserved. `git diff --check` passed;
nothing is staged. The working tree remains intentionally dirty with the existing
Phase 2 changes. Public documentation was the only provider surface accessed.


## Phase 2F — managed PostgreSQL harness hardening

Implemented **2026-12-04 (Asia/Kolkata)**. No external service was contacted in this
batch. No PostgreSQL connection, assessment, migration or integration test ran;
no account/resource creation, billing, staging, commit, push or system installation.
Earlier working changes, production Java, application defaults and exact V1 SQL
are preserved. This section supersedes earlier TLS/mode/preflight implementation
status; the official provider research remains dated evidence, not account approval.

### Enforced client TLS and bounded connection creation

- Both real entry points exclusively call `PostgresItConnections.open`. It pins
  the org.postgresql.Driver class, sslmode verify-full, pgJDBC LibPQFactory and
  PGjdbcHostnameVerifier; GSS negotiation is disabled. No env-supplied SSL factory,
  socket factory, hostname verifier, service file option or arbitrary URL option
  is accepted. Host/database are locally checked against the approved target,
  credentials are separate, and URL validation repeats before pool construction.
- Driver properties are rebuilt for each pool. Optional readable SSL_ROOT_CERT
  selects the trusted CA file; otherwise pgJDBC's standard root trust must exist.
  A successful real connection under this fixed policy requires the driver's
  certificate-chain and endpoint-hostname verification. No certificate acceptance
  result has actually been observed in this batch. Missing/untrusted CA, wrong host
  or handshake failure must stop connection creation, not trigger a TLS fallback.
- Backend pg_stat_ssl is now nullable diagnostic data only. A proxy terminating
  client TLS can correctly yield false/unknown at the backend. This is a general
  transport distinction, not a provider-name bypass or user assertion that TLS
  is secure. Client verification is mandatory regardless of backend telemetry.
  It authenticates the configured endpoint/proxy, not an independently verified
  proxy-to-PostgreSQL internal hop. Provider trust remains part of target approval.
- Existing UTC/pg_catalog startup options, connection/socket/query/lock/idle bounds,
  zero minimum idle and max four execution connections remain. Assessment uses
  only one pool connection and sets the pool read-only. Real startup-option and
  driver behavior still require PostgreSQL verification.

### Role and ownership verification

- Inspect current_database/current_user, exact declared database/login, matching
  session_user, database owner OID, database CREATE privilege and current superuser
  status. No ownership transfers, grants, privilege upgrades or role changes occur.
- A recursive pg_auth_members query traverses ALL reachable membership edges using
  UNION cycle elimination. This intentionally includes NOINHERIT/SET-ROLE-reachable
  possibilities and conservatively over-rejects where newer PostgreSQL grant
  options restrict access. It does not assume NOINHERIT means harmless membership.
- Java policy rejects any reachable role with SUPERUSER, CREATEDB, CREATEROLE,
  REPLICATION or BYPASSRLS, plus broad pg_* roles (except pg_database_owner) and
  neon_/supabase_/rds_/azure_ administrative namespaces. A custom intermediate role
  cannot hide a dangerous parent grant. No membership rows or unreadable catalogs
  fail closed. Role names and snapshot identities stringify as redacted.
- pg_database_owner is the narrow exception because ownership of this exact empty
  disposable database is already required. A scoped owner needs schema creation
  rights in its database, but must NOT retain CREATEDB or broad provider-admin
  membership. This is not a production runtime-role design.
- This does not exhaustively audit every custom SECURITY DEFINER function, object
  grant or future provider privilege mechanism. A dedicated target, explicit role
  review and exclusive test use remain mandatory. Prefix checks are conservative
  additional barriers, not a complete privilege model.

### Strict read-only assessment separation

- New explicit Maven profile `postgres-assess` includes ONLY PostgresAssessmentIT;
  postgres-it includes ONLY PostgresPersistenceIT. Neither profile auto-activates.
  Both use the same existing managed test-scoped pgJDBC/Failsafe versions; no new
  library, dependency version or production database profile was added.
- Failsafe supplies different profile-active properties. Each entry point refuses
  the other's active flag. Selecting both profiles cannot authorize either path.
  Surefire continues excluding all *IT.java from ordinary test/package/verify builds.
- Both modes require an explicit MODE and purpose-specific consent. Assessment
  cannot use execution consent, execution cannot use assessment consent, and
  simultaneous affirmative consents are refused. Missing/invalid mode/consent
  skips before pool creation with a redacted explanation. A skip proves nothing.
- `PostgresItAssessment.run` checks assessment mode before touching JDBC; it sets
  Connection readOnly, REPEATABLE READ and autoCommit false, explicitly sends
  SET TRANSACTION READ ONLY, then requires the server read-only setting to be on.
  It inspects roles/catalogs only and ALWAYS requests rollback, including success.
  It contains no migration resource, repository/DML runner, commit or transition
  into execution. A different mode is rejected before any JDBC operation.
- Report contains booleans, counts, nullable backend TLS telemetry and fixed blocker
  codes, not host/database/login/schema names, URL, password or raw driver errors.
  The assessment entry point prints that report and refuses nonempty blockers.
  Even a blocker-free assessment authorizes NO migration. Connection/setup/test
  errors use the existing redaction handlers and Failsafe-only disabled logging.
- Assessment reports unsafe roles/nonempty provider state without writing anything;
  those findings remain execution blockers. Do not remove provider schemas or kill
  provider sessions to make the report green. No automatic schema-isolation fallback.

### Migration safety retained

Execution still requires a separately authorized execute mode, matching owned test
name/host/role, no superuser/admin capability, CREATE privilege, no existing jobguard,
no other user schemas/public objects/large objects or other client sessions. Fixed
V1 executes only after preflight inside its setup transaction. Per-run job type,
returned-UUID filters, attempt-to-job cleanup join and transactional row deletion
are unchanged. No DROP/TRUNCATE/reset. Schema remains after execution; next run
refuses it. Use a fresh approved disposable database or separately approve a manual
reset. Neither preflight nor assessment can prevent a privileged external actor
changing grants or opening a session afterward; confirm exclusive use separately.

### Future read-only assessment instructions — not authorization

1. Obtain separate approval for the exact target and read-only connection. Verify
   strict ₹0 account/plan/add-on/quota conditions and current terms before resource
   creation or use. Existing cost research is not a perpetual guarantee. Stop if
   zero cost is uncertain. Supabase is still planned primary; Neon Free remains
   an optional disposable test target, not permission to create an account/project.
2. Prepare an approved, exclusively used, separately named empty test database with
   an ordinary owner lacking the prohibited attributes/memberships. Use a direct
   endpoint with trusted root CA and a maintained provider-supported PostgreSQL
   version. Default neondb/postgres names remain rejected; provider-admin default
   roles can also be rejected. No pooler login rewriting has been implemented.
3. Configure credentials privately: JOBGUARD_IT_JDBC_URL, JOBGUARD_IT_DB_USERNAME,
   JOBGUARD_IT_DB_PASSWORD, JOBGUARD_IT_EXPECTED_HOST, JOBGUARD_IT_EXPECTED_DATABASE,
   optional JOBGUARD_IT_SSL_ROOT_CERT. Never pass credential values in chat, command
   arguments/history, tracked files, debug logs or environment dumps.
4. Non-secret control settings: JOBGUARD_IT_MODE selects lowercase assess;
   JOBGUARD_IT_ASSESSMENT_AUTHORIZED and JOBGUARD_IT_DISPOSABLE_CONFIRMED require
   the literal lowercase true (non-secret control flags). Leave JOBGUARD_IT_AUTHORIZED unset or
   nonaffirmative. Activate only postgres-assess; never combine it with postgres-it.
5. Only after separate approval run `./mvnw -Ppostgres-assess verify`. It WOULD open
   the pinned TLS connection and execute read-only catalog inspection; it has NOT
   been run. Inspect skips, blocker report and Failsafe status; no status grants
   permission to migrate. Review results without exposing connection details.
6. A future migration run needs a separate review/approval and purpose switch:
   lowercase execute mode and JOBGUARD_IT_AUTHORIZED affirmative, with assessment
   consent unset/nonaffirmative, and postgres-it alone. That path WOULD execute V1;
   it is not approved here. Assessment success cannot trigger it automatically.

### Actual verification and remaining limitations

- Initial normal suite: 190 passed. A final added assertion then failed test
  compilation because startsWithAny is unavailable in the existing AssertJ version;
  replaced it with supported assertions. No dependency/version change was made.
- Final `./mvnw test`: **191 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
  This is the current result, superseding earlier 157/190 totals. PostgreSQL helper
  breakdown: settings 19, preflight 6, redaction 2, security 26, assessment 6; existing
  application startup/HTTP, lifecycle, retry and repository tests also pass.
- `./mvnw -o -Ppostgres-it -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**.
- `./mvnw -o -Ppostgres-assess -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**.
  Offline compilation used cached artifacts to honor no external-service contact;
  neither entry point ran. Static POM checks confirm separate class/flag selection,
  no profile activation and no global Failsafe/driver dependency.
- Tests use synthetic settings and JDBC doubles; no unit test constructs a pool.
  They verify pinned properties/rejection cases, purpose-specific gates, role-risk
  policy and result mapping, read-only orchestration/query shape, rollback on errors,
  no commit, proxy/backend-TLS independence, and report/exception redaction. The
  actual recursive SQL graph traversal and JDBC read-only semantics remain unproven.
- Actual certificate/hostname enforcement and negative TLS cases, provider endpoint/
  CA behavior, catalog permissions, read-only transaction enforcement, role closure,
  startup options, V1/constraints, concurrency/rollback/cleanup still need separately
  approved real PostgreSQL execution. No database correctness claim is made.
- Ready for review of a future approved Neon Free READ-ONLY assessment, subject to
  verified ₹0 conditions, approved target/credentials/CA, exact empty database and
  scoped-owner setup. It can legitimately report blockers; this is not readiness
  for migration, permission to provision, or proof that any Neon account will pass.

Final Phase 2F review: task-start SHA-256 comparison confirms changes only to
CODEX.md, pom.xml, the five existing harness/settings/preflight source/test files,
plus five new test-only files. No baseline files were deleted; production code,
application defaults, migration and all unrelated pending work match their initial
hashes. Whitespace and credential-signature checks passed; fresh test-report XML
confirms 191/0/0/0. Both profile compile logs show BUILD SUCCESS. Verification logs
contain no artifact downloads or PostgreSQL JDBC URLs; neither database IT has a
Surefire result. `git diff --check` passed and the index is empty. The working tree
remains intentionally dirty with preserved earlier changes.


## Phase 2G — final read-only assessment safety audit

Audited **2026-12-04 (Asia/Kolkata)** against local source/configuration only. No
external services, database connections, assessments, migrations, provisioning,
billing, installs, staging, commits or pushes. Existing working changes preserved.
Provider documentation was NOT re-fetched; the previous dated assessment remains
research evidence, not fresh account/connection certification.

### Findings, corrections and verdict

- **Medium, logging dependency:** connection-diagnostic suppression previously
  depended on the Failsafe Logback file. A different IDE/logging configuration
  could enable Hikari/Spring connection diagnostics containing URLs. Before
  constructing HikariConfig or supplying credentials, the shared factory now
  stops the dedicated fork's Logback context/appenders/reload tasks and disables
  its loggers. Unsupported SLF4J backends refuse setup. It also disables existing
  pgJDBC JUL child loggers and the DriverManager log writer. This affects only the
  opt-in database fork; unit tests use an isolated LoggerContext and never open a
  real pool or change the application's global logging context. Maven redaction
  configuration and exception sanitization remain additional protections.
- **Low, incomplete rollback coverage:** read-only/isolation/auto-commit setup
  occurred outside the rollback block. Rollback is now attempted after partial
  setup errors too. Rollback failure cannot report success; when a primary failure
  already exists it is preserved and the rollback error is suppressed, then both
  are sanitized at the entry-point exception boundary. Connection/pool closing
  still belongs to the entry point's try-with-resources. Failed rollback cannot
  prove server cleanup; actual behavior remains unverified.
- **Regression gap, profile combinations:** centralize the existing exclusive
  profile gate and use it in BOTH entry points. Four truth-table cases cover neither,
  execution-only, assessment-only and both, using both valid authorization sets.
  Both profiles active always produce no settings before driver/pool creation.
  Purpose-specific mode/consent checks still run for the permitted profile.
- No remaining blocking code defect was identified in the reviewed assessment
  paths. Verdict: suitable for review before a separately approved read-only
  assessment, NOT proof of real PostgreSQL/TLS behavior or approval to connect.

### Confirmed separation, TLS and output boundaries

- Assessment never calls ScriptUtils, a migration resource, a repository, DML,
  commit, or migration setup. Its reference to the migration IT's static nested
  redaction handler invokes no outer fixture lifecycle. SQL consists solely of
  SET TRANSACTION READ ONLY and fixed catalog SELECT/recursive SELECT statements.
- Read-only mode is requested via both pool/JDBC settings and explicit PostgreSQL
  transaction SQL, with REPEATABLE READ and server setting confirmation. Success,
  catalog failure and partial setup all request rollback. No fallback turns a
  refusal, rollback error or failed read-only confirmation into a write-capable run.
- Offline effective-POM inspection with BOTH profiles selected showed both active
  flags true and only PostgresAssessmentIT in merged includes. The shared gate
  refuses both modes even if class-selection merge behavior changes. Nothing was
  run to establish this: effective-pom is configuration generation only.
- Missing/nonaffirmative consent, wrong/missing mode or mismatched profiles stops
  before any pool. Unsafe supplied URL/trust paths refuse locally. The approved
  URL must match the declared single endpoint/database and permits only optional
  verify-full; custom factories/verifiers/socket/service/options are rejected.
- Driver class, validating SSL factory, verify-full and hostname verifier remain
  pinned. Backend TLS true/false/null neither grants permission nor disables
  certificate/hostname verification. This supports proxy-terminated TLS logically;
  an actual trusted handshake and wrong-CA/wrong-host refusals have not been tested.
- Reports and refusal messages use fixed codes, booleans/counts and redacted
  identities. Driver failures lose raw messages/causes/suppressed details at the
  JUnit boundary; safe SQLSTATE remains. No secret values were read or introduced.
  Do not enable Maven/JVM debug/environment dumps, custom instrumentation or
  intentionally re-enable logging after the guard. The harness does not control
  external process monitors, debuggers or provider-side logs.

### Conservative preflight rejections — intentionally unchanged

- Provider schemas/public extension objects and provider client sessions can make
  an otherwise readable managed database fail EXECUTION eligibility. Assessment
  can read/report those blockers, then exits refused; that is not a migration or a
  need to delete provider data. Database-scoped session counts do not count sessions
  in other databases but are only a point-in-time observation, not exclusivity proof.
- A harmless custom role whose name starts with a provider prefix, or reachable
  read-only pg_monitor membership, may be conservatively rejected. NOINHERIT and
  newer SET-option restrictions can over-reject inaccessible parent grants too.
  No name-based exceptions, permission relaxation or provider-session ignore list
  was added. Use an explicitly reviewed ordinary scoped owner instead.
- Default Neon owner/admin membership remains prohibited despite rolsuper=false.
  This is an intended security refusal, not a false positive to bypass. Owner OID,
  exact current/session identity, no administrative attributes, CREATE privilege,
  empty test database and no existing jobguard schema requirements remain intact.
- Supabase pooler routing-login/current_user mismatch remains unsupported; direct
  identity is required. Neither provider's default database name fits the test-name
  contract. Supabase remains planned primary; Neon Free is an optional disposable
  test candidate. Provider role/catalog/connection state has not been inspected.

### Actual verification

- `./mvnw test`: **201 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
  Ten new database-free regressions: four profile combinations, two isolated logging
  checks, three setup-failure stages and one rollback-failure/redaction scenario.
  Existing TLS, authorization, role, report, JDBC orchestration and application
  database-free startup tests remain passing. No database IT result was produced.
- `./mvnw -o -Ppostgres-assess -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**.
- `./mvnw -o -Ppostgres-it -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**.
- `./mvnw -o -Ppostgres-assess,postgres-it help:effective-pom` with temporary-file
  output: **BUILD SUCCESS**; merged flags/includes were inspected, not executed.
  Offline checks used cached artifacts and made no external-service request.
- Unit evidence validates policy and JDBC-double orchestration only. It does not
  validate the actual SQL traversal, server-enforced read-only behavior, driver
  handshake or managed-provider permissions. Those are outstanding real-server
  requirements, as are future migration/constraint/locking/recovery tests.

### Exact prerequisites for separately approving the FIRST Neon assessment

1. Review the current source/diff and authorize ONLY one read-only assessment of a
   specific identified target. No migration, reset, resource creation, new account
   or billing permission follows from this approval. Any needed provisioning is a
   separate decision, after current official pricing/account checks.
2. Establish the actual unchanged Free plan, no paid add-ons/payment activation,
   no prior paid liabilities and sufficient quota; confirm strict ₹0 operation for
   that account. Historical public pricing and budget alerts are insufficient. If
   zero cost is uncertain, stop. No account has been inspected here.
3. Use an approved exclusively disposable named database matching the existing
   jobguard_it naming contract, with no application data or existing jobguard schema.
   Have a narrowly scoped ordinary database owner without CREATEDB, CREATEROLE,
   superuser, replication, bypass-RLS or broad/provider-admin memberships. The
   assessment may discover other blockers; never auto-fix them or kill sessions.
4. Independently verify the approved direct endpoint/port/database/role and trusted
   CA provenance. Supply private credentials and trust configuration using the
   environment names documented in Phase 2F. A readable certificate file is not
   proof of its provenance; never paste secrets in chat or command arguments.
5. Set only assessment consent and disposable confirmation to the required exact
   affirmative value, MODE to assess, with execution consent unset/nonaffirmative.
   Select ONLY postgres-assess. Confirm no debug flags, custom log configuration
   re-enabling diagnostics, or credential dumps. Missing-settings skips do not
   establish approval, successful contact or suitability.
6. After that separate approval, the command is `./mvnw -Ppostgres-assess verify`.
   It WOULD connect and issue catalog/read-only transaction SQL; it has NOT run.
   Review the redacted report and Failsafe status. Blockers mean stop; even an empty
   blocker list requires a NEW explicit review/authorization before migration.

Phase 2G final preservation review: only CODEX.md and seven existing harness/
regression-test files changed. Task-start hashes confirm POM, V1, production code,
application defaults and all unrelated pending files are unchanged; no files were
added or deleted. `git diff --check`, changed-file whitespace/credential-signature
checks and verification-log review passed. Fresh Surefire totals are 201/0/0/0,
with neither database entry-point report present. Nothing is staged; the existing
working changes remain intentionally uncommitted.


## Phase 2H — manual Neon Free preparation guide

Official sources checked for this batch on **2026-12-04 (Asia/Kolkata)**; guidance
only. No Neon login/account inspection, signup, project/database/role creation,
SQL, database connection, assessment or integration test was performed. Only
CODEX.md changes. No installs, billing activation, staging, commit or push.
The current account/plan and actual managed catalog remain unverified.

### Reverified official free-plan conditions

| Source | Finding and restriction |
| --- | --- |
| [Neon pricing](https://neon.com/pricing) | PostgreSQL Free is $0, has no trial expiry and requires no credit card. Includes 100 projects, 100 CU-hours/project/month and 1 GB PostgreSQL storage/project. |
| [Free limits](https://neon.com/faqs/free-plan-limits-and-quotas) | 10 branches/project; 20 GB total PostgreSQL storage/account; 5 GB public network transfer/project/month. Idle compute scales to zero after five minutes. Compute/network exhaustion suspends service until the next period; storage growth and excess branch creation are blocked. No Free overage billing. |
| [Plans and paid extras](https://neon.com/docs/introduction/plans) | AI Gateway can require a card and purchased prepaid credits even while the organization stays Free. Do not enable it, buy credits, upgrade, or activate other products. IP Allow/private networking are paid-plan features, not required for this plan. |
| [Project management](https://neon.com/docs/manage/projects) | Console New Project supports name, region, services and PostgreSQL version selection. Settings provides project management/deletion. |
| [Roles and passwords](https://neon.com/docs/manage/roles) | Default/Console roles have neon_superuser membership; SQL-created roles do not automatically receive it. First passwords for passwordless SQL roles cannot be set by Console reset. SQL password text can enter query histories; documented mitigation uses a temporary password followed by Console reset, which preserves role attributes/memberships. |
| [Database creation](https://neon.com/docs/manage/databases) | Console Add database accepts a name and owner. Console-created databases also grant privileges to neon_superuser; SQL-created databases avoid that automatic grant. Project/control-plane administration remains a trust boundary. |
| [TLS](https://neon.com/docs/connect/connect-securely), [pgJDBC](https://jdbc.postgresql.org/documentation/ssl/) | verify-full checks endpoint certificate/hostname. Neon documents proxy TLS termination and ISRG Root X1 trust. pgJDBC LibPQFactory has its own root-file configuration; do not assume the macOS trust store is automatically selected. |
| [Connection pooling](https://neon.com/docs/connect/connection-pooling) | Choose direct connections for session settings/migrations; transaction pooling is not the initial target. |
| [PostgreSQL compatibility](https://neon.com/docs/reference/compatibility) | PostgreSQL 17 is a supported candidate; selecting it does not establish V1/JDBC correctness. |

No payment method, paid plan, extra subscription or purchased credits is needed
for the intended Free PostgreSQL test. Free quota enforcement is not an immutable
account-wide spending cap: someone can still upgrade/buy another product. Verify
the exact organization remains Free, with no payment activation/prior paid liability;
stop on any card requirement, paid estimate or uncertain charge. Budget alerts do
not guarantee ₹0. Never intentionally exhaust quota; keep only tiny synthetic data.

### Manual steps — project first; no automatic actions

1. In your own browser, use Neon's official signup/Console. Authenticate privately;
   no credentials or connection details belong in chat. Select a personal Free
   organization, not an existing paid or marketplace-billed organization. Do not
   use a paid trial, upgrade flow or bundled deployment integration.
2. Confirm the organization plan says Free/$0 and needs no card. If it asks for
   payment details or an upgrade, stop before submitting. Do not add a payment method.
3. Select New Project. Suggested name: **jobguard-it-free**. Choose an available
   nearby region offered on Free. Enable PostgreSQL only; leave Auth, Functions,
   Object Storage, AI Gateway, Realtime, Data API and integrations disabled/unselected
   where controls exist. Do not activate a paid option to hide/disable another feature.
4. Expand PostgreSQL settings and select **17** if offered on Free; otherwise stop
   and review the offered version. Keep the default small Free compute (0.25 CU)
   and five-minute scale-to-zero behavior; no larger paid capacity.
   Use a fresh project/default branch, never a clone of an application database.
5. Review the Free/$0 selection, then manually select Create project. Review the
   plan and usage page again. Do not run quickstart SQL, create tables/extensions,
   connect an app or enable integrations. The default database/owner are bootstrap
   resources, NOT the harness target/credential.
6. Stop for the separate role/bootstrap review below. This assistant has created
   nothing and has no approval to connect or execute that bootstrap SQL.

### Recommended database and role contract

- Database: **jobguard_it_neon_001**, matching the actual harness pattern
  jobguard_it_[a-z0-9_]{8,48}. Do not rename/use neondb or an application database.
- Login/owner: **jobguard_it_owner**. Required attributes: LOGIN, NOSUPERUSER,
  NOCREATEDB, NOCREATEROLE, NOREPLICATION, NOBYPASSRLS; NOINHERIT is sensible but
  does not bypass our recursive membership check. No provider-admin/broad pg_*
  memberships. The role must own only the dedicated test database and have its
  database CREATE privilege. Database ownership allows schema creation without
  giving CREATEDB authority over other databases.
- This is a restricted disposable TEST OWNER, not a production runtime role and
  not a database-enforced read-only login. Assessment enforces read-only at the
  connection/transaction layer. A plain SELECT-only role would fail owner/CREATE
  requirements, so do not substitute it silently.
- Prefer SQL-created ordinary-role provisioning over Console Add role. No role
  bootstrap is executed or approved in this task. Never use the default privileged
  owner in the harness simply because it can connect.
- Password bootstrap needs a separate reviewed private workflow. Do not create a
  passwordless role and assume Console Reset will initialize it. Do not place the
  lasting password in SQL text/query history. The documented temporary-password
  then Console-reset approach needs review before use; temporary credentials also
  require private handling and immediate invalidation before test privileges/use.
  `command -v psql` found no psql here; do not install it or substitute an improvised
  credential-logging script. No secret-bearing bootstrap SQL/template was created.
- After separately approved role provisioning, the later manual database UI path
  is: project/default branch -> Postgres database -> Databases -> Add database ->
  the proposed name -> select jobguard_it_owner as owner -> Create. If the scoped
  role is unavailable or requires unexpected grants, stop; do not select an admin
  owner as a workaround. A stricter SQL-created database avoids the extra provider
  admin grant but requires its own reviewed bootstrap/ownership plan.

### Private credentials and TLS

- In the future Connect dialog, select the named database and scoped role; disable
  Connection pooling and use the exact direct hostname/port. Keep that information
  private. Do not paste/export the full provider credential-bearing URI into chat,
  tracked files or Maven arguments.
- Our JDBC URL must contain no user/password; it accepts the selected target and
  only optional verify-full, while the factory independently enforces it. Provider
  copy/paste URLs using require mode or extra channel_binding/options are rejected;
  do not change the parser/TLS policy to accept them casually.
- Obtain the public CA PEM from the official trust source linked in Neon's TLS
  guide (ISRG Root X1 at Let's Encrypt), verify its provenance and store it outside
  Git. Set JOBGUARD_IT_SSL_ROOT_CERT to that readable file. No client private key,
  nonvalidating factory or CA/hostname bypass is needed. An unexpected certificate
  chain is a reason to stop, not turn off verification. No CA was downloaded here.
- Prefer macOS Keychain/password manager for the lasting database password. Load
  credentials into a dedicated terminal/IDE environment privately, without shell
  tracing, history-bearing password commands or -D credential arguments. If using
  an owner-only local file, .env.postgres-assess.local is currently ignored; apply
  owner-only permissions, verify ignore status locally and never stage it. Maven
  does NOT automatically load .env files. No credential file was created here.
- Required private environment names: JOBGUARD_IT_JDBC_URL, JOBGUARD_IT_DB_USERNAME,
  JOBGUARD_IT_DB_PASSWORD, JOBGUARD_IT_EXPECTED_HOST, JOBGUARD_IT_EXPECTED_DATABASE;
  optional trust override JOBGUARD_IT_SSL_ROOT_CERT. Never send their values in chat.
  Clear the terminal environment/close the session after a future run.

### Later assessment checklist — do not execute now

- Explicit separate approval names the actual target and READ-ONLY assessment only.
- Free/no-card/no-paid-feature state and quota headroom verified in your account.
- Scoped ordinary owner and fresh named empty database prepared under separately
  approved bootstrap; no jobguard schema or application/customer data.
- Direct endpoint, exact role/database, CA provenance and private environment ready.
- Non-secret controls: MODE is assess, ASSESSMENT_AUTHORIZED and
  DISPOSABLE_CONFIRMED are true (each with the JOBGUARD_IT_ prefix); execution
  AUTHORIZED stays unset/nonaffirmative. Activate postgres-assess ONLY.
- Close/disconnect bootstrap editors and other clients. Do not kill provider
  sessions or disable their checks if managed activity still causes refusal.
- No debug/environment dumps, automatic migrations or postgres-it activation.
- Only AFTER approval: `./mvnw -Ppostgres-assess verify`. It WOULD connect; it has
  NOT been run. Review skips and the redacted blocker report. No report outcome
  authorizes V1. Any migration needs a separate explicit approval.

Remaining incompatibilities: broad default roles, unknown grants/provider catalog
objects/client sessions, missing CA trust, strict URL format, default database names,
version/startup-option behavior and cold-start timeouts. Backend TLS false is now
acceptable diagnostic data behind a proxy, while client verification stays mandatory.
Do not increase limits or weaken preflight merely to get a passing result. All
real-server behavior, including the read-only catalog query itself, is unverified.

To conserve quota, close clients/editors so compute can idle. Later cleanup can
manually delete ONLY the dedicated disposable project through Settings/General,
after separate review/approval; no deletion was performed. No paid upgrade is an
acceptable response to exhausted quota under this policy.

Next step: manually verify/create ONLY the Free test project if you choose, then
confirm plan/no-card/PostgreSQL-only status WITHOUT secrets. Before any bootstrap
SQL or first assessment connection, explicitly review/approve the scoped role and
password-bootstrap method. Once that preparation is completed and reviewed, request
separate read-only connection approval. No assistant external connection is approved.

Verification scope: documentation only; tests were not rerun. The last actual suite
result remains Phase 2G's **201 passed, 0 failures/errors/skips**, historical evidence,
not a new run. No implementation, dependency, migration or harness setting changed.


## Phase 2I — Neon role bootstrap design (NOT executed)

Official sources reviewed **2026-12-05 (Asia/Kolkata)**. Only public documentation
and local files inspected; no provider login, API call to an account, database
connection, SQL, resource creation, installation, staging, commit or push. Only
CODEX.md is modified. Existing production code, migrations and pending work remain.

### Feasibility verdict and primary sources

**The privilege/ownership blueprint is documented, but a complete bootstrap meeting
ALL current requirements is NOT established. Authentication is blocked.** This task
explicitly forbids real passwords in SQL/files/logs, including temporary ones. The
previous Phase 2H discussion of temporary-password rotation is not an authorized
solution under this stricter requirement. Do not execute even a partial bootstrap
until a compliant first-credential procedure is established and separately approved.

| Official source, verified 2026-12-05 | Evidence / limit of evidence |
| --- | --- |
| [Neon roles](https://neon.com/docs/manage/roles) | SQL-created ordinary roles and NOLOGIN roles are supported. Default/Console roles receive broad provider-admin membership. First-password SQL and reset restrictions prevent treating Console reset as passwordless-role initialization; password statements can be retained in query histories. |
| [Neon databases](https://neon.com/docs/manage/databases) | Additional databases and explicit owner selection are supported. Most CREATE DATABASE options except TABLESPACE are supported. SQL creation avoids the extra neon_superuser object grant applied by Console/API creation. Actual owner assignment/catalog permissions are not tested. |
| [Neon database access](https://neon.com/docs/manage/database-access) | Limited roles require explicit privileges. Public/default privileges and provider-owned built-in functions still matter; absence of admin membership is not a complete audit of every callable function. |
| [PostgreSQL 17 CREATE ROLE](https://www.postgresql.org/docs/17/sql-createrole.html) | Ordinary role attributes can prohibit cluster-level administration; NOLOGIN/PASSWORD NULL can stage ownership without authentication. |
| [PostgreSQL 17 CREATE DATABASE](https://www.postgresql.org/docs/17/sql-createdatabase.html) | The executor needs CREATEDB, and SET ROLE ability to assign another owner. CREATE DATABASE cannot run in a transaction block. Owner role itself need not have CREATEDB. |
| [PostgreSQL 17 GRANT](https://www.postgresql.org/docs/17/sql-grant.html), [membership](https://www.postgresql.org/docs/17/role-membership.html) | Grant direction and SET/INHERIT options matter. Granting the test-owner role to a bootstrap administrator does not grant the administrator role to the test owner. Owner rights are broader than a single schema privilege. |
| [Neon API create-role reference](https://neon.com/docs/reference/api/branches/create-project-branch-role) | No verified API path from the inspected reference establishes secret-free first-password initialization of an ordinary SQL role while retaining the required privilege restrictions. An API's existence is not proof it solves this. |
| [Pricing](https://neon.com/pricing), [Free quotas](https://neon.com/faqs/free-plan-limits-and-quotas) | Free PostgreSQL needs no card; current limits include 100 projects, 100 CU-hours/project/month, 1 GB/project, 5 GB transfer/project/month, 10 branches/project and 20 GB account-wide storage. Free quota exhaustion restricts/suspends instead of billing overages. Actual account/paid-product state remains unknown. |

Do not confuse database ownership with CREATEDB. The test owner can own this one
database and create its migration schema while lacking the ability to create other
databases/roles. However, ownership inherently permits broader DDL within that
owned database: it is not a SELECT-only or production runtime role. This is the
minimum ownership model compatible with today's preflight, not a claim of absolute
privilege confinement against trusted provider administrators.

### Intended final role contract

Project **jobguard-it-free**, on its own fresh default test-only branch; database
**jobguard_it_neon_001**; role **jobguard_it_owner**. PostgreSQL 17 is the explicit
syntax target for the templates below.

- Final role: LOGIN, NOSUPERUSER, NOCREATEDB, NOCREATEROLE, NOREPLICATION,
  NOBYPASSRLS; NOINHERIT as defense in depth, with NO direct parent-role grants.
  NOINHERIT alone is not sufficient because our preflight traverses all grants.
- Own only the new dedicated database, including its normal CONNECT/CREATE rights.
  No pg_read_all_data/pg_write_all_data/pg_monitor/provider-admin membership, no
  cross-project administrative authority and no grants on unrelated application data.
- V1 later creates a fresh fixed jobguard schema under this owner. No jobguard
  schema, migration tables, extensions or sample application data are created
  during bootstrap. No broad GRANT ALL or pre-created schema to bypass preflight.
- Bootstrap is performed by a separate existing provider administrator, never the
  assessment login. Provider administration remains trusted; final metadata must
  be reviewed and temporary membership changes explicitly cleaned up.

### Numbered MANUAL procedure and approval gates

**All SQL below is a design template, not a verified or currently executable Neon
recipe. No block contains a password. Stop at any mismatch/error; no automatic
retries, IF NOT EXISTS adoption, DROP, reset or privilege escalation workaround.**

1. **Gate A — manual account/project review approval.** In your own Neon Console,
   select the intended organization and confirm Free/no payment activation/no paid
   extras/available quota. Select jobguard-it-free and its exact test-only branch.
   If absent, separate project-creation approval is required; use New Project,
   Postgres-only and the Free setup described in Phase 2H. Never use an existing
   application project or a production branch clone. Stop on charges/uncertain terms.
2. **Gate B — authentication design must be resolved BEFORE mutation.** Establish a
   provider-documented first-credential method satisfying the no-password-in-SQL/
   files/logs requirement. No such end-to-end method has been verified here. Console
   default roles, password-in-SQL and speculative API operations are not approved
   fallbacks. Do not proceed to steps 3–8 while this gate is unresolved.
3. **Gate C — explicit bootstrap connection + SQL/creation approval.** After Gate B,
   navigate project -> branch -> SQL Editor; select the bootstrap/default database
   and its separate administrative login. Alternatively use an already-approved
   TLS client; no software installation is authorized. Confirm identities privately.
   This is an administrative bootstrap connection, NOT postgres-assess permission.
   First inspect whether either requested name already exists; any existing name
   requires review instead of alteration/reuse:

```sql
-- Future approved bootstrap connection only; inspect metadata, no secrets.
SELECT EXISTS (SELECT 1 FROM pg_catalog.pg_roles
               WHERE rolname = 'jobguard_it_owner') AS role_exists,
       EXISTS (SELECT 1 FROM pg_catalog.pg_database
               WHERE datname = 'jobguard_it_neon_001') AS database_exists;
```

4. After approved absence checks, stage a non-authenticating ordinary owner:

```sql
-- NOT EXECUTED. Passwordless staging only; cannot authenticate the harness.
CREATE ROLE jobguard_it_owner
    NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE
    NOREPLICATION NOBYPASSRLS NOINHERIT PASSWORD NULL;
```

   SQL-created role support does not establish every actual provider permission.
   If Neon rejects the requested attributes, stop. Do not create a Console admin
   role and assume administrative membership can be stripped successfully.
5. Prefer creation by the approved bootstrap administrator with the dedicated
   owner selected. PostgreSQL requires SET ROLE authority over that new role;
   inspect the administrator's existing grant/ADMIN option first. If specifically
   approved, the following PG17 option changes allow the admin to SET the ordinary
   role without granting the reverse administrative membership. Replace only the
   administrator identifier with the verified current bootstrap role, not a secret:

```sql
-- DIRECTION: ordinary owner granted TO bootstrap administrator, never the reverse.
-- Each statement is independently reviewed; retain a record of prior membership.
GRANT jobguard_it_owner TO "BOOTSTRAP_ADMIN_ROLE" WITH INHERIT FALSE;
GRANT jobguard_it_owner TO "BOOTSTRAP_ADMIN_ROLE" WITH SET TRUE;
```

   The bootstrap login still needs its own CREATEDB capability and ADMIN authority
   over this newly created role; provider admin membership alone is not universal
   authority over arbitrary pre-existing roles. Never grant CREATEDB to the test
   owner. A denied grant is a STOP, not a reason to add neon_superuser to it.
6. Run database creation as a separate standalone command outside BEGIN/COMMIT,
   only after its separate resource/SQL approval. This PG17 template uses template0
   to avoid copying user objects from a customized template; actual Neon acceptance
   of the chosen combination is pending, not certified by generic PostgreSQL docs:

```sql
-- Bootstrap administrator remains the executor; test owner receives ownership.
CREATE DATABASE jobguard_it_neon_001
    OWNER jobguard_it_owner
    TEMPLATE template0
    ENCODING 'UTF8';
```

   Console alternative: project -> correct branch -> Postgres database -> Databases
   -> Add database -> requested name -> choose jobguard_it_owner -> Create. It is
   conditional on that SQL-created role being selectable and incurs the documented
   additional provider-admin grant; review that trust boundary separately. If the
   owner is unavailable, stop. Do not select the default owner as a workaround.
7. Verify role attributes, no parent-role memberships and exact owner OID without
   querying password catalogs. Run from the approved bootstrap connection:

```sql
SELECT r.rolcanlogin, r.rolsuper, r.rolcreatedb, r.rolcreaterole,
       r.rolreplication, r.rolbypassrls,
       NOT EXISTS (SELECT 1 FROM pg_catalog.pg_auth_members m
                   WHERE m.member = r.oid) AS no_parent_memberships
FROM pg_catalog.pg_roles r WHERE r.rolname = 'jobguard_it_owner';

SELECT d.datdba = r.oid AS intended_owner,
       pg_catalog.has_database_privilege(r.oid, d.oid, 'CONNECT') AS can_connect,
       pg_catalog.has_database_privilege(r.oid, d.oid, 'CREATE') AS can_create_schema
FROM pg_catalog.pg_database d
JOIN pg_catalog.pg_roles r ON r.rolname = 'jobguard_it_owner'
WHERE d.datname = 'jobguard_it_neon_001';
```

   Each SELECT must return exactly one row. Ownership/privileges/parent absence
   must be true; all administrative flags false. LOGIN remains false at the staging
   point. The planned test owner has no path to the bootstrap admin; the incoming
   admin membership above is not a parent grant to the owner. Template contents,
   other clients/default ACLs and exact provider state still need the later assessment.
8. Only after the separate compliant authentication method is verified and approved
   may the final login be enabled. No PASSWORD-value SQL is supplied:

```sql
-- Only AFTER compliant credential provisioning; not a password-init workaround.
ALTER ROLE jobguard_it_owner LOGIN;
```

   Remove only the temporary incoming bootstrap SET grant when it is no longer
   needed and separately reviewed. Creator ADMIN grants may have been automatic;
   inspect their grantor/dependencies and timing before removal. Do not use CASCADE
   or revoke arbitrary existing memberships. Re-check metadata after authentication
   setup: password operations do not justify changed administrative privileges.
9. **Gate D — separate READ-ONLY assessment approval.** Close bootstrap clients;
   privately configure direct endpoint, approved CA, exact owner/database and
   assessment-only flags. postgres-assess uses the owner's LOGIN, never an admin
   or SET ROLE session (current_user/session_user must match). Run only after new
   connection approval. A blocker report means stop; no migration is authorized.

### Password/authentication conclusion

No real or temporary password was read, written or included in SQL/docs. The only
password-related template is PASSWORD NULL. A placeholder replaced with a real
password would violate this task's restriction just as a lasting password would.
Neon's documented temporary-value-then-Console-reset method reduces lasting-secret
exposure but does NOT meet a literal ban on any real password in SQL/history.
A prepared statement, hidden terminal input or cleared editor history does not
establish server-side statement-history confidentiality. Locally computed SCRAM
verifiers/psql password commands are not a documented escape from Neon's plaintext
first-password requirement. No such workaround is recommended or attempted.

After a compliant method is established, Roles -> selected scoped role -> Reset
password can rotate an initialized credential privately, followed by Keychain/
password-manager storage and process environment loading. That UI does not solve
initialization of the passwordless role above. Never paste passwords/API tokens/
URLs into chat, tracked files, command arguments, debug output or SQL templates.

### Smallest safe next adjustment / alternative

- Keep all ownership/privilege/TLS/isolation checks. First seek official confirmation
  of a no-plaintext-in-SQL initial credential flow for an ordinary scoped owner.
  Alternatively a provider-confirmed generated-credential creation flow plus
  supported privilege demotion would need independent documentation and verification;
  it is NOT assumed to exist. No support message/API call has been sent.
- A separate passwordless/IAM transport could be evaluated only if documented for
  this exact ordinary role with pgJDBC, no paid feature and no new installation.
  It is not supported by today's password-based harness or approved here.
- If no compliant Neon route exists, use an already-provided explicitly free
  PostgreSQL environment whose administrator can provision the required owner and
  credentials without SQL-secret exposure. No such environment is currently known;
  do not claim an unverified hosted free tier meets the requirement. Otherwise
  retain database-free unit/mocked tests at ₹0; they do not validate PostgreSQL.

Next action: review this blueprint and the authentication blocker. Obtain a
secret-free official clarification/link for compliant first-credential provisioning
before approving any bootstrap SQL or role/database creation. Approval of design
alone cannot override the no-secret rule or authorize an assessment connection.

Verification: documentation/static design only; SQL templates have NEVER executed.
No tests rerun; latest actual suite remains Phase 2G's historical 201 passing tests.
No production code, migration, dependency, profile or safety check changed.

Phase 2I preservation check: task-start hashes confirm only CODEX.md changed; no
files added/deleted and no changes to production code, migrations, dependencies,
harness, or prior pending files. `git diff --check` and documentation whitespace
checks passed; the index remains empty. No tests, SQL or external account/database
operations were executed for this design-only batch.


## Historical credential provisioning comparison — superseded by Phase 2J (2026-12-05)

Research and documentation only. No account login, account API request, database
connection, SQL, resource creation, billing change, installation, staging, commit
or push. All existing code/security checks remain unchanged. This is the final
comparison for this research batch; no additional harness security layers proposed.

**Decision:** A and B have no verified supported end-to-end Neon procedure under
the existing constraints. C (Aiven PostgreSQL Free) has a documented free service
and Console-generated credential path, so it is the ONE recommended next manual
qualification candidate. It is NOT a proven drop-in preflight pass. If approval
requires confirmed end-to-end compatibility before any provisioning/metadata
inspection, none of the three options currently qualifies: keep provisioning paused.
Do not describe the entire blocker as resolved by discovering another free plan.

### Evidence and comparison (official sources checked 2026-12-05)

| Requirement | A: Neon Console/API login + demotion | B: Neon passwordless SQL role + credential initialization | C: Aiven PostgreSQL Free |
| --- | --- | --- | --- |
| Dedicated database ownership | Neon documents owner selection; possible in principle. | Ordinary role can be designated owner without CREATEDB. | Extra databases and DBA management documented; exact ownership assignment to the generated service user remains conditional on ordinary SQL privileges/SET ROLE authority. |
| Avoid/remove broad admin membership | Default Console/API role receives neon_superuser. No official supported permanent-demotion workflow was verified. Generic REVOKE examples for custom roles are not proof this managed membership can be removed. | SQL creation avoids automatic neon_superuser; current plain-role design fits privilege requirements in principle. | Lower-privileged service users are documented, but exact generated-role attributes/membership closure were not specified in sources reviewed; do not assume them safe or rely only on their name. |
| Credential without user SQL/query history | Provider-generated password requires no user password-bearing SQL; demotion remains unresolved. | Explicitly blocked: Console/API reset cannot initialize PASSWORD NULL. Documented first-password SQL can enter history. | Console generates a random service-user password without asking you to submit a password SQL statement. No guarantee about all provider-internal logs is asserted. |
| Available on free service | Ordinary role/database management has no documented separate Free charge. | SQL role creation is supported, but no verified secret-free initial credential workflow. | Free is documented; Console service-user management has no separate paid requirement in the reviewed docs. |
| Existing preflight | Rejects neon_superuser and dangerous reachable attributes; no approved way shown to remove them. | Ownership/memberships can fit; passwordless role cannot authenticate today's password-based harness. | CONDITIONAL, not verified: owner, attributes, memberships, clean database, zero other clients, CA and catalog access must pass unchanged checks. |
| Charges | Free quotas restrict instead of billing overages. Paid plans/add-ons/purchases remain prohibited. | Same Free billing rules. | Genuine no-card Free tier; upgrades require payment activation. Free service/account state must be confirmed; no paid tier, trial dependency or upgrades authorized. |

Sources:
- [Neon role management](https://neon.com/docs/manage/roles): generated credentials,
  automatic administrator membership, SQL-role distinction and first-password limits.
- [Neon database access](https://neon.com/docs/manage/database-access): custom-role
  GRANT/REVOKE guidance does not establish demotion of managed administrator roles.
- [Neon database management](https://neon.com/docs/manage/databases): owner selection
  and SQL creation support. [Pricing](https://neon.com/pricing) and
  [Free quotas](https://neon.com/faqs/free-plan-limits-and-quotas): cost restrictions.
- [Aiven Free tier](https://aiven.io/docs/products/postgresql/concepts/pg-free-tier):
  no card/time limit; 1 CPU, 1 GB RAM/storage; max_connections 20; one PostgreSQL
  service per organization; no pooling/integrations and possible inactivity shutdown.
- [Aiven service users](https://aiven.io/docs/products/postgresql/howto/manage-service-users):
  Connect -> Users -> Add service user/Create user; random password generation.
- [Aiven security guidance](https://aiven.io/docs/platform/reference/security-best-practices):
  reserve avnadmin for administration, use lower-privileged service users normally.
- [Aiven databases](https://aiven.io/docs/products/postgresql/howto/create-database)
  and [DBA tasks](https://aiven.io/docs/products/postgresql/concepts/dba-tasks-pg):
  extra database creation, CREATE ROLE/DATABASE and GRANT/REVOKE administration.
  These do not prove the exact generated user's final grants or template contents.
- [Aiven pricing](https://aiven.io/pricing/postgresql) and
  [Free PostgreSQL](https://aiven.io/free-postgresql-database): $0/no card, bounded
  dedicated resources/networking. Choose Free explicitly, not Developer or a trial.

### What is and is not established

Do NOT claim A is impossible on every Neon deployment: supported demotion was not
verified in official documentation. Equally, do not promise REVOKE neon_superuser
or ALTER ROLE NOCREATEDB alone works or persists across provider reconciliation.
NOINHERIT does not satisfy our membership traversal. No speculative API field is
assumed. B is contradicted by the documented initial-password limitation. A later
reset of an already initialized role is a different operation.

C resolves the documented USER-SUPPLIED-password-SQL problem through provider
credential generation. It does not prove provider-internal statement redaction,
least-privilege membership, metadata access, database ownership or global isolation.
Aiven administration can be broad; avnadmin is not an assessment credential. The
existing preflight does not enumerate every possible Aiven administrative role by
name, so a manual privilege review must not equate an unrecognized membership name
with a harmless one. No code change/extra security subsystem is proposed here.

### Exact manual steps proposed for approval — C qualification ONLY

1. Approve only the manual Free-service/user setup and a separately scoped
   administrative read-only metadata review, with no migrations/test execution.
   No actions in this list have happened; existing service/project availability
   and account/billing state are unknown. If approval is not given, stop here.
2. In your own Aiven Console, select/create a dedicated test-only project after
   approval. Services -> Create service -> PostgreSQL -> Free/$0. Free placement
   is provider-selected; do not upgrade to choose a region. Suggested service name
   jobguard-it-free. Confirm no payment method/trial dependency/paid plan/add-on;
   if Free is unavailable or cost is uncertain, cancel rather than selecting paid.
3. After its separately approved creation, service -> Connect -> Users -> Add
   service user/Create user. Name it jobguard_it_owner. Let the provider generate
   the password; retain it only in Keychain/password manager/private environment,
   not chat, SQL Editor, logs, screenshots, files or shell command arguments. Choose
   the ordinary/non-replication configuration if offered; do not assume defaults.
4. STOP before application/test connections. Under the separately approved metadata
   review, use the provisioning administrator privately to inspect this NEW user's
   attributes, effective memberships and ownership-assignment authority. Aiven's
   PG Studio uses avnadmin, so it is an ADMIN connection; it must never be confused
   with postgres-assess. Do not execute anything automatically or reveal admin URLs.
   Require no SUPERUSER/CREATEDB/CREATEROLE/REPLICATION/BYPASSRLS or broad access.
   If a safe restriction/removal is not documented/authorized, stop rather than try
   arbitrary revocations or changing preflight. Permission inspection itself needs
   connection approval; none is granted by this research task.
5. Only after that succeeds, separately approve creation of an empty dedicated
   database named jobguard_it_aiven_001 owned by jobguard_it_owner. Console's documented
   Add database UI does not establish an owner selector, so do NOT assume ownership
   matches. Use separately reviewed standard PostgreSQL owner-assignment SQL through
   the administrator if permitted, including required SET ROLE authority. The test
   role must not receive CREATEDB to solve this. If assignment is unsupported, stop.
   No new SQL bootstrap script is provided or executed in this credential decision.
6. Confirm exact owner OID, role attributes/memberships and empty catalog; do not
   install extensions/sample data. Provider schemas/public objects/clients may cause
   refusal. Do not delete provider objects, kill sessions or weaken isolation checks.
   Use the provided CA and direct service endpoint with our pinned verify-full policy;
   no OS tools need installation merely to prepare the manual Console plan.
7. After a NEW explicit read-only connection approval, privately load existing
   JOBGUARD_IT_* assessment settings, use only postgres-assess and review the
   redacted report. No migrations, postgres-it execution or paid upgrades. A refusal
   ends the attempt. This is qualification, not a claim the existing harness passes.

If the exact Aiven owner/privilege/isolation contract cannot be established, there
is no verified fully compatible route among A/B/C. Stop cloud bootstrap, retain the
existing database-free tests, and report the specific unmet requirement. No more
invented layers, admin-role exceptions, temporary-secret SQL, or unrelated services.
The guaranteed no-new-resource fallback remains local unit/mocked tests, which do
not verify real PostgreSQL. Supabase remains planned primary application persistence;
this alternative concerns only the disposable test target.

Verification scope: documentation only; tests not rerun. Phase 2G's 201 passing
unit tests remain historical evidence. Code, dependencies, V1, profile configuration
and all harness safety checks are preserved; no credentials were read or requested.


## Phase 2J — native macOS PostgreSQL testing preparation (2026-12-05)

Documentation/design only. Read AGENTS, status, POM, V1 and the PostgreSQL harness.
Verified workspace/Git root: `/Users/divvyas/jobguard`. No software download/install,
database connection, SQL, migration, role/database creation, cloud operation,
staging, commit or push. Existing code and all prior working changes are preserved.

### Read-only Mac inspection and limits

- `sw_vers`: macOS **27.2.1**, build **26B131**; `uname -m`: **arm64**.
- No psql/postgres/pg_ctl/initdb on PATH. Homebrew exists at /opt/homebrew/bin/brew.
- No Postgres.app found in /Applications or ~/Applications; no PostgreSQL package
  in Homebrew Cellar/opt, /usr/local opt, /Library/PostgreSQL or usual MacPorts path.
- No PostgreSQL data directory found in the usual Postgres.app Application Support,
  Homebrew var locations, nor matching PostgreSQL LaunchAgents/LaunchDaemons.
- Follow-up permitted process/listener inspection found no postgres/postmaster,
  matching TCP listener, or usual .s.PGSQL socket marker. Nothing was contacted.
  This is point-in-time evidence, not proof about custom paths, other users,
  alternate names/ports or unmounted backups. Never initialize over existing data.
- Initial sandbox process listing was denied; the read-only follow-up succeeded.
  `brew list --versions` attempted a metadata fetch despite NO_AUTO_UPDATE, which
  failed DNS resolution; no installation occurred. Direct Cellar checks corroborate
  no PostgreSQL formula. Avoid repeating Homebrew inventory/network side effects.

### Installation recommendation — manual, NOT performed

Use **Postgres.app with PostgreSQL 17**, latest available 17.x patch (official page
currently lists 17.12). Universal binary supports Apple Silicon; macOS requirement
10.15+ is satisfied by the reported host. PG17 is a maintained conservative baseline
for the existing SQL; future Supabase server-major parity must be checked separately.
Do not assume testing PG17 proves compatibility with every Supabase version/service.

1. After separate approval, manually download ONLY from the official downloads
   page, choosing the PostgreSQL 17 bundle. No paid client, cloud account, card,
   subscription or metered database charge is needed. Uses existing Mac resources.
2. Move to /Applications and open. Ordinary per-user cluster operation does not
   need root. Copying into /Applications may require an administrator on a managed
   Mac; do not bypass policy. The optional system-wide /etc/paths.d instructions
   use sudo and are unnecessary: use the bundled binary's absolute path instead.
3. After separate initialization approval, choose a NEW dedicated test cluster/data
   directory; stop if it already exists. Suggested TCP port **55432**, recheck free
   before use. Initialize creates local files and default databases; it is not a
   read-only operation and has NOT happened. Never reset/reuse an unknown cluster.
4. Use the app's Start/Stop server controls. Stop before closing if needed; retain
   data directories. Do not uninstall/delete data, upgrade existing clusters or
   enable network sharing. Configure listener **127.0.0.1 only**, not '*'.
5. Installation confirmation without connection: app shows PostgreSQL 17 and the
   bundled `/Applications/Postgres.app/Contents/Versions/17/bin/psql --version` and
   postgres --version show the intended binaries. ps/lsof can inspect local startup.
   `psql`, `pg_isready`, SQL and harness profiles would contact a server: wait for
   separate connection approval before using them. None was invoked here.

**Authentication:** Postgres.app defaults to local trust/passwordless access. Do
not use that default as proof that the test password is checked. Configure SCRAM
on the NEW cluster before test access, reviewing ordered pg_hba.conf rules so no
broader trust rule wins. Only loopback TCP is needed for the harness. Preserve
admin access during bootstrap; never blanket-edit another cluster's HBA/config.
Postgres.app's server settings support password management; PostgreSQL's bundled
psql `\password` can initialize an ordinary role with a client-encrypted SCRAM
credential without a plaintext password SQL literal/history entry. This removes
the Neon-specific first-password limitation. No real credentials have been read,
written or requested; use private prompts/password manager, no shell arguments,
recorded terminal sessions, SQL literals or debug/echo logging.

### Smallest proposed harness change — NOT implemented

- Add a typed transport setting, e.g. proposed JOBGUARD_IT_TRANSPORT values
  **remote-tls** (default when absent) and **local-loopback** (explicit opt-in).
  Keep existing MODE assess/execute and their separate authorizations unchanged.
- Initial local support accepts ONLY canonical literal **127.0.0.1**, exact approved
  explicit port and approved database in an authority-form JDBC URL. No localhost
  DNS names, other 127/8 spellings, IPv6 aliases, remote names/IPs, host lists,
  percent-encoded authorities, user-info, Unix-socket/short JDBC URLs or fallback.
  Supporting IPv6 later is unnecessary for the first local test.
- Local URL permits no driver overrides; code pins sslmode=disable, GSS disabled,
  standard TCP socket behavior and existing bounded timeouts. Reject supplied TLS,
  SSL-factory, socket-factory, service/options and alternate-host parameters. Repeat
  transport/endpoint validation in connection factory before any pool/network work,
  including directly constructed Settings. No automatic fallback from TLS failure.
- Remote mode still pins verify-full, trusted CA and hostname verification, with
  existing URL restrictions. Selecting local mode with any cloud endpoint refuses
  BEFORE connection. Selecting remote mode on loopback still requires verified TLS.
- Carry transport into the redacted assessment report; current report hardcodes
  clientTLS=verify-full, so it must not falsely describe plaintext loopback as TLS.
  Backend pg_stat_ssl remains diagnostic, never an authorization bypass.
- Retain exact database/current/session identity, owner OID, CREATE permission,
  recursive administrative-role rejection, empty namespace/public objects/large
  objects, no other test-database clients and existing-jobguard refusal. Assessment
  remains server-read-only + rollback and cannot migrate. Same bounded pools and
  per-run UUID/type cleanup; no DROP/TRUNCATE/reset or normal-build activation.
- Add pure tests for explicit/default transport, exact loopback/port validation,
  remote-target rejection under local mode, alias/socket/URL-override rejection,
  direct Settings revalidation, remote TLS regression and truthful redacted reports.
  No production JDBC changes, new dependency or Maven profile is needed.
- Trust boundary: plaintext loopback does not protect against a compromised Mac or
  a deliberately configured local port forward. Confirm the listener is the approved
  local postgres process, not SSH/proxy forwarding. A literal-loopback parser alone
  cannot prove where an externally configured tunnel ultimately forwards traffic.

### Proposed manual role/database preparation — SQL NOT executed

After separate installation/initialization AND connection/SQL approval:

1. Review the exact local cluster, binaries, data directory, port and bootstrap
   administrator privately. Check database/role names first via approved metadata
   inspection; if either name already exists, STOP, do not alter/adopt it.
2. As the local bootstrap administrator, create an ordinary NOLOGIN role named
   **jobguard_it_owner** with NOSUPERUSER, NOCREATEDB, NOCREATEROLE, NOREPLICATION,
   NOBYPASSRLS and no parent-role memberships. No admin/monitoring grants needed.
3. Set password_encryption to scram-sha-256 in the private admin session; initialize
   the role's first password through interactive psql `\password jobguard_it_owner`,
   then enable LOGIN. No password SQL literal, output capture, file or chat value.
4. As administrator, create **jobguard_it_local_001**, OWNER jobguard_it_owner,
   TEMPLATE template0, ENCODING UTF8, outside a transaction block. Owning this one
   database provides migration schema privileges without CREATEDB/CREATEROLE.
   The bootstrap admin may be superuser; the harness credential must never be.
5. Revoke PUBLIC CONNECT/TEMP on this NEW test database and explicitly permit its
   owner to connect. Require SCRAM for the exact role/database over 127.0.0.1/32;
   inspect rule ordering, do not allow cleartext password/trust authentication for
   harness access. These changes affect only newly approved test resources.
6. Verify owner OID, LOGIN, dangerous flags false, no parent roles, clean catalogs
   and migration CREATE privilege. Close the bootstrap connection to the test DB
   before assessment. No application data or sample extensions should be created.
7. Only AFTER the proposed harness change is reviewed/tested and a separate local
   read-only connection is approved, configure existing JOBGUARD_IT_* credential,
   target and assessment-consent names privately, plus the new local transport flag.
   This flag does not exist today; current harness still requires verify-full.
   No invocation is supplied as a runnable local shortcut before implementation.
8. A successful assessment is NOT migration permission. First V1/test execution
   needs separate explicit approval. Schema is deliberately left afterward; reruns
   must refuse it. Prepare a separately approved fresh database (e.g. local_002)
   rather than resetting, overwriting or automatically deleting the original.

Database ownership is intentionally broader than runtime DML permissions, confined
here to an exclusively disposable test database. This does not isolate against the
trusted local administrator or guarantee exclusivity forever; stop on unexpected
clients/objects/roles, not auto-repair. No new security subsystem is proposed.

### Official references checked 2026-12-05 and verification scope

- [Postgres.app downloads](https://postgresapp.com/downloads.html): PG17 Universal
  bundle/version and macOS support.
- [Installation/authentication](https://postgresapp.com/documentation/install.html):
  app installation, initialization, trust default, SCRAM setup, data paths.
- [CLI tools](https://postgresapp.com/documentation/cli-tools.html): bundled tools;
  absolute paths avoid the optional privileged global PATH setup.
- [Postgres.app license](https://raw.githubusercontent.com/PostgresApp/PostgresApp/master/LICENSE):
  use without license fee. No paid client/cloud product is required.
- [PostgreSQL 17 psql](https://www.postgresql.org/docs/17/app-psql.html): private
  password prompt/client encryption and binary --version option.
- [Password authentication](https://www.postgresql.org/docs/17/auth-password.html):
  SCRAM and password_encryption; [CREATE DATABASE](https://www.postgresql.org/docs/17/sql-createdatabase.html):
  owner assignment, template0 and standalone creation.

No Maven tests rerun: only documentation changed, with no production/test/config
change to verify. Historical Phase 2G result is **201 passed, 0 failed/errors/skips**;
not a fresh Phase 2J result. No PostgreSQL integration/assessment profile, server
connection or migration was invoked. All real PostgreSQL verification is pending.
Next approval: manual Postgres.app PG17 installation only; initialization/bootstrap,
local-mode code implementation, assessment and migration remain separately scoped.
Supabase Free remains the planned cloud database subject to future current pricing,
actual account checks and the permanent strict zero-cost policy; no cloud action.


## Phase 2K — explicit local PostgreSQL 19 transport (2026-12-05)

Implemented in test harness only. No cluster initialized/server started, user or
database created, database contacted, SQL/migration executed, software installed,
cloud resource/billing activated, staging, commit or push. Existing working changes
and production Java, POM/dependencies, default application configuration and V1 are
preserved. Supabase Free is the eventual PLANNED cloud target; Neon/Aiven remain
out of scope unless explicitly requested again.

### Implemented transport and safety contract

- New optional environment selector **JOBGUARD_IT_TRANSPORT** accepts exact values
  **local-loopback** or **remote-tls**. Absent means remote-tls; blank/unknown values
  refuse after the authorization gate. Transport is independent of assess/execute.
- Local mode accepts ONLY the literal endpoint **127.0.0.1:55432**, database
  **jobguard_it_local_001**, with exact matching declared host/database. URL must
  exactly match the authority-form JDBC URL for that target, with NO query string,
  user-info or fragment. Even an explicit sslmode parameter is rejected: driver
  policy belongs to code. Aliases/localhost, other IPs/ports/databases, IPv6, encoded
  variants, multiple hosts, short/socket URLs, service/socket factories and arbitrary
  driver properties cannot activate this local exception. No DNS resolution needed.
- Local driver properties pin sslmode=disable and gssEncMode=disable. Normal pgJDBC
  TCP behavior applies; no alternate socket factory supplied. Existing query/lock/
  socket/connection timeouts, pg_catalog search path and UTC remain. The local
  exception cannot be selected for a remote URL; no TLS-failure fallback exists.
- Remote mode retains verify-full, LibPQFactory and PGjdbcHostnameVerifier, plus
  approved CA handling. Merely pointing remote mode at loopback never disables TLS.
  Local mode refuses CA overrides. Shared validation repeats before pool/driver/
  logging setup and before building driver properties, including direct Settings
  callers. Missing credentials/null mode/transport refuse without echoing values.
- Assessment reports transport=local-loopback and clientTLS=false for local mode;
  remote report continues stating enforced verify-full. Backend SSL telemetry is
  diagnostic only. Reports/settings/exceptions retain redaction and log suppression.
- Existing execution/assessment profile exclusivity and purpose-specific consent
  remain: one mode cannot authorize the other; both profiles or both affirmative
  consents cannot run a database path. Missing required configuration skips BEFORE
  connection, with variable names/reason only. A skipped test is not DB verification.
- No preflight behavior changed: exact current/session identity, owner OID,
  non-superuser and recursive administrative-role restrictions, schema CREATE
  permission, empty database, no other client sessions/large objects/user objects,
  existing-jobguard refusal all remain. Preflight comments now describe both
  transports. Assessment SQL stays server-read-only with rollback, never migration.
  Existing per-run job-type/UUID cleanup is unchanged; no DROP/TRUNCATE/reset added.

### PostgreSQL 19 assumptions and remaining setup

The prior read-only inspection found Postgres.app 3.0, PG19.0 bundled binaries,
an empty default data location, a configured var-19 path but no initialized cluster
or PostgreSQL server. This task uses those findings/user-provided environment;
it does not initialize/start anything. Static V1/repository/preflight review found
no PG19-specific incompatibility. PostgreSQL 17 was a recommendation, not a code
requirement. Existing managed pgJDBC **42.7.11** is unchanged; actual PG19 driver,
metadata, SCRAM, read-only, constraints, locks and transaction behavior remain
UNVERIFIED until separate approved real-server tests. No SQL was executed here.

After separate approval, manually initialize a NEW test-only PG19 cluster in an
unused data directory, pin listening to 127.0.0.1 and port 55432, and secure the
fresh cluster's authentication. Postgres.app's trust default is not acceptable
proof of password authentication. Review HBA ordering; require SCRAM for test TCP.
Under separate bootstrap/connection approval create ordinary jobguard_it_owner
with no dangerous flags/parent memberships, privately initialize SCRAM credentials
with bundled psql's interactive password mechanism, and create the dedicated empty
jobguard_it_local_001 from template0 with that owner. The bootstrap administrator
is never the harness login. Stop if names/data paths already exist; preserve them.

The new contract deliberately fixes database name to local_001: the earlier draft's
local_002 rerun suggestion is NOT accepted by local-loopback. After an approved
migration the schema remains and subsequent runs must refuse it. Do not rename
or reset an existing database automatically. A rerun needs a separately reviewed
fresh-cluster/disposable-target plan preserving the original data, or a separately
approved future contract change; no automatic destructive cleanup workaround.
Plaintext loopback trusts the local Mac; confirm the listener is the intended
postgres process, not a local tunnel/proxy. It is not protection against a compromised
host, external forwarding, or concurrent administrative changes after preflight.

### Future local read-only assessment — instructions, NOT authorization

1. Obtain separate approval for initialization/start and role/database bootstrap;
   complete/review the conditions above. No migration follows from that approval.
2. Obtain NEW explicit approval for a read-only connection to this exact local
   target. Close other clients in the dedicated test database; never kill them
   automatically. Confirm port ownership and expected role/database identities.
3. Privately load JOBGUARD_IT_JDBC_URL, JOBGUARD_IT_DB_USERNAME,
   JOBGUARD_IT_DB_PASSWORD, JOBGUARD_IT_EXPECTED_HOST, JOBGUARD_IT_EXPECTED_DATABASE.
   Credential values must never enter chat, tracked files, process arguments,
   command history, Maven debug output or test reports. Use a private password
   manager/non-echoing prompt and process environment; do not dump the environment.
4. Set non-secret controls: JOBGUARD_IT_TRANSPORT=local-loopback,
   JOBGUARD_IT_MODE=assess, JOBGUARD_IT_ASSESSMENT_AUTHORIZED=true,
   JOBGUARD_IT_DISPOSABLE_CONFIRMED=true. Leave JOBGUARD_IT_AUTHORIZED and
   JOBGUARD_IT_SSL_ROOT_CERT unset. These settings alone are not approval.
5. ONLY after that approval, `./mvnw -Ppostgres-assess verify` WOULD open the local
   connection and execute read-only catalog SQL. It has NOT run. Never combine
   profiles. Review redacted blockers/skips/failures and stop on any refusal.
6. Successful assessment does not authorize postgres-it or V1. Execution requires
   separate review/approval, execute mode and its own consent with assessment consent
   absent. No database connection has been authorized by this implementation task.

### Actual Phase 2K verification

- Initial `./mvnw test` failed test compilation: the new test used an unsupported
  AssertJ hasMessageNotContaining overload. Split into two supported assertions;
  no dependencies changed and no tests ran on that failed attempt.
- Final `./mvnw test`: **268 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
  Includes **67 new PostgresItLocalTests** cases plus all 201 existing tests.
  Tests cover exact local target, aliases/remote/encoded/socket/host-list rejection,
  port/database checks, URL overrides, explicit/default remote TLS, CA refusals,
  separate consent/missing credentials, profile combinations, direct-call rejection
  before pool construction, redaction and unchanged isolation blocker reporting.
- `./mvnw -o -Ppostgres-it -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**.
- `./mvnw -o -Ppostgres-assess -DskipTests -DskipITs test-compile`: **BUILD SUCCESS**.
  Offline compilation used cached artifacts; no integration-test lifecycle or
  assessment entry point ran. POM profile activation/class exclusions are unchanged.
- Surefire XML confirms 268/0/0/0 with no *IT reports; the application no-DataSource
  startup and HTTP health tests passed. Invalid direct-call tests assert no pool
  construction; no unit test opens a valid PostgreSQL connection. Neither database
  was contacted; no real PostgreSQL behavior is claimed from these local/mocked tests.
- Logs: /private/tmp/jobguard-2k-unit.log (initial compilation failure),
  /private/tmp/jobguard-2k-unit-final.log, /private/tmp/jobguard-2k-it-compile.log,
  /private/tmp/jobguard-2k-assess-compile.log. Do not confuse HTTP startup/health
  checks with PostgreSQL assessment/integration execution.

Ready for technical review before separately approved local cluster setup. The
next safe action is approval of manual NEW PG19 cluster initialization/configuration
only; starting, bootstrap SQL, assessment and migration require explicit scoped
approval. Strict zero-cost policy remains; no cloud database or paid service needed.


## Phase 2L — cluster preparation paused at private password prompt (2026-12-05)

User authorized fresh local initialization/configuration but explicitly required
stopping for interactive credential setup. Read AGENTS/status and verified Git
root /Users/divvyas/jobguard. No cluster was initialized or server started; no SQL,
connection, application role/database, migration, IT, installation, cloud action,
staging, commit or push. Existing Phase 2K and earlier working changes preserved.

**Selected dedicated data directory:**
`/Users/divvyas/Library/Application Support/Postgres/jobguard-it-19`.
It was ABSENT (not a symlink) during inspection. Parent is owned by UID 501,
mode 0755, empty; default var-19 is also absent. No data was modified or created.
Port **55432** had no TCP listener. Process inspection found only Postgres.app's
GUI, no PostgreSQL server. Recheck path/port immediately before manual execution;
these are point-in-time checks, not reservations. Do not use the default var-19
cluster or Postgres.app Initialize shortcut for this specifically configured setup.

### Blocker and manual initialization — command NOT executed

Bundled PG19 initdb help and official documentation confirm --pwprompt and
--auth-host/--auth-local=scram-sha-256. The secure simplest path needs the USER to
enter a bootstrap administrator password privately in their own Terminal. The
assistant must not collect it, generate/pipe a secret, use --pwfile, or put a real
password in shell arguments/history, SQL, logs or repository files. No initialization
attempt was made; this is a deliberate user-interaction stop, not an initdb failure.

The following command uses only non-secret parameters. Run manually only in a
private Terminal without recording/debug tracing. Store the new distinct password
in a password manager, not chat. Run as your normal macOS user, never sudo/root.
The bootstrap administrator created by initdb is necessary for cluster setup and
must never be the later non-superuser harness credential. No application role or
JobGuard database is created by this command; initdb necessarily creates its standard
postgres/template0/template1 databases and internal system catalogs.

```sh
(
  umask 077
  JOBGUARD_PGDATA='/Users/divvyas/Library/Application Support/Postgres/jobguard-it-19'
  if [ -e "$JOBGUARD_PGDATA" ] || [ -L "$JOBGUARD_PGDATA" ]; then
    printf '%s\n' 'STOP: target already exists; inspect it without overwriting.'
    exit 1
  fi
  /Applications/Postgres.app/Contents/Versions/19/bin/initdb \
    --pgdata="$JOBGUARD_PGDATA" \
    --username=jobguard_cluster_admin \
    --pwprompt \
    --auth-host=scram-sha-256 \
    --auth-local=scram-sha-256 \
    --encoding=UTF8 --locale=C \
    --set=listen_addresses=127.0.0.1 \
    --set=port=55432 \
    --set=password_encryption=scram-sha-256 \
    --no-instructions
)
```

Port must also still be free (`lsof -nP -iTCP:55432 -sTCP:LISTEN` is a read-only
listener check, not a database connection). Stop if an unexpected listener appears.
The guard refuses ANY existing path, even an empty directory, to avoid accidental
reuse; this is stricter than initdb's own empty-directory acceptance. Never remove
or rerun blindly over a partially initialized directory after failure. --set stores
the non-secret settings in postgresql.conf as part of initialization. No config
file or prepared password file was written by the assistant. Default owner-only
initdb directory permissions plus umask 077 are intended; they are not yet verified
on generated files. PostgreSQL stores a SCRAM verifier internally, not a reusable
plaintext password in these commands/configuration files.

### Required verification after the user's manual initialization

Before ANY server start, inspect PG_VERSION=19, owner=current macOS user, data
directory mode 0700 and private config-file permissions (normally 0600), no unexpected
symlinks or files, and read generated postgresql.conf/pg_hba.conf. Confirm effective
listen_addresses=127.0.0.1, port=55432, password_encryption=scram-sha-256; check
include/auto.conf overrides too. All active HBA authentication rules must use SCRAM,
with no trust/password/remote CIDR rules, and no external-interface listening. Stock
loopback IPv6 HBA entries do not enable IPv6 listening; the listener stays IPv4-only.
Unix-socket rules are SCRAM too; the JDBC harness uses explicit TCP, no socket fallback.
No generated configuration exists today, so none of these intended settings can be
reported as inspected/passed yet. Do not query password catalogs or expose verifiers.

After that read-only verification and explicit start approval, the user can use
these commands for THIS dedicated cluster, never another data path (NOT run here):

```sh
/Applications/Postgres.app/Contents/Versions/19/bin/pg_ctl \
  -D '/Users/divvyas/Library/Application Support/Postgres/jobguard-it-19' \
  -l '/Users/divvyas/Library/Application Support/Postgres/jobguard-it-19/server.log' \
  -w start

/Applications/Postgres.app/Contents/Versions/19/bin/pg_ctl \
  -D '/Users/divvyas/Library/Application Support/Postgres/jobguard-it-19' \
  -m fast -w stop
```

Fast stop terminates sessions and rolls back active transactions; confirm this is
only the dedicated test cluster and coordinate clients first. Do not use immediate
stop, delete pid files/data, or enable Postgres.app auto-start for this cluster.
Starting the server is not a database-connection or migration authorization.
Application role/database bootstrap, read-only assessment and V1/IT execution remain
separate later approvals. No Maven tests rerun: documentation/read-only environment
inspection only; historical Phase 2K evidence remains 268 passing database-free tests.

Official reference checked 2026-12-05:
[PostgreSQL 19 initdb](https://www.postgresql.org/docs/19/app-initdb.html) documents
private password prompting, owner-only defaults, standard bootstrap databases and
--set persisting configuration. Supabase Free remains planned cloud persistence;
Neon/Aiven are out of scope. The local-only path needs no cloud billing/resources.
