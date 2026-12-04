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

- Active project: `/Users/divvyas/jobguard`.
- Origin: `https://github.com/DIV-VYAS26/JOB-GUARD.git`.
- Branch: `main`, tracking `origin/main`; baseline commit `e5cec78`.
- All four existing commits were preserved by cloning. The original
  `/Users/divvyas/jobqueue` folder and parent Git repository are out of scope.
- Current milestone: foundation/bootstrap. This is not yet a working background
  job processor. This batch adds engineering instructions and status tracking.

## Implemented features

- Java 21 compilation target; Spring Boot 3.5.16; Maven Wrapper pins Maven 3.9.11.
- `JobGuardApplication` starts the application and component scanning.
- `GET /health` returns HTTP 200 and JSON `{"status":"UP"}` through Spring MVC
  and embedded Tomcat. This is HTTP liveness, not database or worker readiness.
- Application name is `jobguard`; server port is `${PORT:8080}`.
- Direct dependencies: Spring Web and Spring Boot Test (test scope only).
- One random-port HTTP integration test checks status, JSON content type, and
  the typed health response.
- Local exclusions in `.git/info/exclude` protect unrelated FreeModel tooling,
  local tooling/configuration, and common credential files. They are not shared
  through commits. Tracked `.gitignore` excludes build output and common secrets.

## Tests and verified results

No Maven tests or application runtime checks were run in this clone during this
instructions-only batch. No dependencies were installed or changed.

Earlier audit evidence from `/Users/divvyas/jobqueue`, whose source and test
files matched this clone at setup:

| Check | Result and scope |
| --- | --- |
| Existing Surefire report, November 15 | 1 test, 0 failures, 0 errors, 0 skipped; historical report, not a fresh execution. |
| Offline `./mvnw -o compile`, December 4 | Passed incrementally; existing classes were up to date, not a clean rebuild. |
| Offline `./mvnw -o verify`, December 4 | Blocked before tests: missing `surefire-junit-platform:3.5.6`. |
| Offline `./mvnw -o clean verify`, December 4 | Blocked before cleaning: missing `maven-clean-plugin:3.4.1`. |
| Existing JAR smoke check, December 4 | HTTP 200, `application/json`, `{"status":"UP"}`; process stopped afterward. This verifies the old packaged artifact. |

This batch: both new Markdown files were inspected and passed explicit final
newline/trailing-whitespace checks. `git diff --check` passed; tracked files had
no differences from HEAD. Git status showed only `AGENTS.md` and `CODEX.md` as
untracked additions. These documentation checks do not establish application
test success.

## Architecture decisions and boundaries

### Implemented

- Conventional Maven layout and a single Spring Boot application.
- Current flow: HTTP client -> Tomcat -> Spring MVC -> health controller -> JSON.
- Java release 21 is explicit in the POM. The earlier audit used JDK 23.0.2;
  runtime availability and suitability should be checked when needed.
- Maven Wrapper avoids requiring a global Maven installation.

### Planned or proposed; not implemented

- Supabase PostgreSQL will store durable jobs and execution history; Flyway will
  manage schema changes. README lists JPA/Hibernate as the planned ORM; an earlier
  audit proposed explicit Spring JDBC for queue SQL. Persistence approach remains
  to be agreed before implementation; neither dependency exists yet.
- JobGuard will own job state, atomic claiming, leases, attempts, retry scheduling,
  and crash recovery. Target at-least-once execution with idempotent effects.
- Google Cloud Workflows will coordinate email-specific external steps. It must
  not duplicate JobGuard's job ownership/recovery logic. Track workflow execution
  and final outcomes; starting a workflow is not proof of email delivery.
- Verify Razorpay webhook signatures over raw request bytes. Use event and
  business deduplication constraints; persist verified payment state and the
  confirmation-email job in one database transaction before acknowledging.
- Email delivery needs a provider and stable idempotency identifiers; exactly-once
  delivery must not be assumed. Provider choice is pending.
- No local Docker, WSL, or Linux installation. Google Cloud worker hosting must
  support execution between requests; deployment configuration is undecided.

## Current blockers and constraints

- Fresh automated verification remains unverified in this clone. Earlier offline
  builds lacked the test provider and clean plugin listed above; recheck the cache
  when testing is approved. More transitive artifacts may need resolution.
- Dependency downloads require approval. Do not work around this by installing
  unrelated tooling or weakening tests.
- No database configuration, migrations, job model, job APIs, workers, retries,
  recovery, payment integration, email integration, dashboard, or deployment exists.
- Cloud account/resource availability is not established by this repository.
  Credentials must not be requested in chat or stored in tracked files.
- Git history and repository isolation are established; there is no current Git
  setup blocker. No commit, push, deployment, or cloud creation is authorized by
  this documentation batch.

## Planned cloud integrations

All entries below are planned, not connected or verified:

- Supabase PostgreSQL: isolated development storage, least-privilege database
  access, verified TLS, and an appropriate direct/pooler connection strategy.
- Razorpay Test Mode: verified server-side payment events and duplicate handling.
- Google Cloud Workflows: confirmation-email orchestration and result tracking.
- Email provider: sender identity, templates, test recipients, and delivery API.
- Google Cloud SDK and deployment: authenticated local development, selected
  project/region, IAM, cloud build/deployment, and a suitable worker runtime.
- Secret Manager and service identities for deployed credentials; private local
  configuration for development. Spring Boot does not automatically load `.env`.
- React + TypeScript dashboard: secured backend monitoring and recovery APIs.

## Next development milestone

Proposed next milestone: job lifecycle contract, followed by durable persistence.
Requires approval before starting.

1. Agree the minimal states, allowed transitions, and failure/retry semantics.
2. Implement a small lifecycle model with meaningful transition tests.
3. With approval, resolve Maven artifacts and run tests; report actual outcomes.
4. Then choose persistence access, add Flyway/Supabase storage and job APIs, and
   test against isolated PostgreSQL before adding workers and crash recovery.

Later milestones: worker reliability; verified payment-to-email flow; cloud
orchestration/deployment; monitoring dashboard. None is implemented yet.
