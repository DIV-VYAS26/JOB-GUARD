# JobGuard development status

Last updated: 2026-12-04 (Asia/Kolkata).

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

- Active project and verified Git root: `/Users/divvyas/jobguard`.
- Origin: `https://github.com/DIV-VYAS26/JOB-GUARD.git`; `main` tracks `origin/main`.
- Phase 1 lifecycle and retry policy are implemented and verified by focused and
  full Maven test runs. Ready for review and a separately approved commit.
- Existing history is preserved. The original `/Users/divvyas/jobqueue` folder and
  parent Git repository are out of scope. No Phase 1 commit or push is authorized.

## Implemented features

- Java 21 compilation target; Spring Boot 3.5.16; Maven Wrapper pins Maven 3.9.11.
- Spring Boot application with `GET /health` returning HTTP 200 and JSON
  `{"status":"UP"}`. This is HTTP liveness, not database or worker readiness.
- Application name `jobguard`; server port `${PORT:8080}`.
- Direct dependencies remain Spring Web and Spring Boot Test (test scope only).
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

## Tests and verified results

### Current Phase 1 verification — 2026-12-04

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
- No jitter, sleeping, scheduling, worker claims, lease expiry, crash-recovery
  transitions, mutable job entity, database schema, or new REST endpoints exist.

### Planned; not implemented or authorized

- Spring JDBC is the proposed persistence approach for explicit queue SQL and
  transaction boundaries, subject to Phase 2 implementation review. README still
  lists JPA/Hibernate; that plan must be reconciled when the persistence decision
  is approved. Neither JDBC/JPA nor Flyway dependencies have been added.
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
- No database, migrations, workers, job REST APIs, recovery, payments, email,
  frontend, or deployment is implemented. Persistence integration needs a separate
  approved batch and a verified zero-cost development option.
- Cloud account/resource availability and current pricing are unverified. Do not
  activate integrations, billing, subscriptions, or resources based on the roadmap.
- Do not commit or push Phase 1 until user review and explicit approval.

## Planned integrations and roadmap

1. Phase 1: lifecycle and retry policy — implemented and hardened; latest full
   suite has 70 passing tests, no failures, errors, or skips. Earlier focused run
   had 63 passing tests before the six new hardening cases.
2. Phase 2: Supabase PostgreSQL persistence — next milestone, not started.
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

## Next milestone: Supabase persistence

Phase 1 is verified and ready for review; do not commit or push without approval.
Only in a separately approved Phase 2 batch, agree the persistence approach,
verify a strictly zero-cost database option, and implement durable job storage
and migrations. Defer job REST endpoints to Phase 4.

### Required decisions before persistence/workers

- Attempt accounting for worker crashes: decide when an attempt is reserved or
  consumed, how abandoned executions are recorded, and how crash loops reach
  exhaustion. Completed-attempt semantics must be mapped explicitly to future
  claim/start accounting; no worker behavior is implemented yet.
- Database state/schema invariants: define authoritative job/attempt records,
  legal states and count constraints, due-time indexes, retry-policy snapshots,
  idempotency uniqueness, and conditional ownership/version checks. Worker claim
  and stale-completion behavior must be tested with PostgreSQL semantics later.
- Timestamp overflow: specify operational delay/timestamp bounds and precision;
  validate `Instant + Duration` and PostgreSQL timestamp ranges independently of
  the retry multiplication cap. Do not assume the full Java Duration range is
  schedulable in a database.
- Supabase free-plan/billing risk: verify current official plan limits, billing
  requirements, overage/upgrade behavior, and whether strict zero-cost operation
  can be guaranteed before use. Record dated authoritative sources. Pricing has
  not been verified in this batch; do not create resources or enable billing.
  If ₹0 cannot be guaranteed, stop and propose a safer alternative.
