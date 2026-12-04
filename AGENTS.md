# JobGuard engineering instructions

- At the beginning of each task, read `CODEX.md`, inspect relevant existing code,
  configuration, and tests, and check the working directory, Git root, and status.
  Work in this repository; do not modify the parent/home Git repository or the
  preserved `/Users/divvyas/jobqueue` folder.
- Implement features in small, organized batches within the approved scope.
  Preserve existing user changes and explain important technical decisions,
  tradeoffs, and verification results so the user can learn.
- Write meaningful tests for behavior and failure cases when changing code.
  Run checks appropriate to the change. Never invent test results: distinguish
  fresh results, historical evidence, skipped checks, and blocked checks.
- Never expose or commit secrets. Use placeholders in examples, private local
  configuration for development, and managed secrets for deployed services.
  Never ask for passwords, keys, or tokens in chat.
- Do not install Docker, WSL, or Linux locally. Do not install dependencies
  without user approval. Prefer the existing Maven Wrapper and approved managed
  services; do not trigger unapproved downloads during checks.
- Do not commit, push, deploy, or create cloud resources without user approval.
  Check staged changes before any approved commit. Preserve GitHub history and
  the existing README unless changes are explicitly authorized.
- After meaningful work, update `CODEX.md` with actual implementation status,
  verification evidence and its scope, decisions, blockers, and the next step.
  Clearly separate implemented behavior from plans and proposals. Keep entries
  concise and replace stale status rather than accumulating duplicate claims.
- Stop after completing the approved batch and report changes, checks, and
  limitations. Wait for approval before starting another task.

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

`CODEX.md` tracks project state; this file defines engineering rules. The current
application is only a Spring Boot health endpoint. Consult the implementation,
not the planned architecture in the README, to determine what exists.
