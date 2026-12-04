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

`CODEX.md` tracks project state; this file defines engineering rules. The current
application is only a Spring Boot health endpoint. Consult the implementation,
not the planned architecture in the README, to determine what exists.
