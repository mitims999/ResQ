# ResQ working instructions

- Read `CODEX.md` at the start of every new task to understand progress, decisions, and outstanding work. Check its claims against current files when relevant.
- Treat `ResQ_Project_Specification_Updated.md` as the primary project specification. Flag conflicts or proposed departures explicitly; do not silently change the stack or architecture.
- Update `CODEX.md` at the end of every task, including analysis-only tasks, whenever meaningful new information is established.
- Record completed work, important technical decisions and their reasoning, files modified, dependency and environment changes, database changes, tests and evidence, errors, unresolved issues, and the next recommended step. State when relevant categories had no changes or were not verified.
- Label functionality clearly: **PLANNED** (proposed), **IN PROGRESS** (started but incomplete), **IMPLEMENTED** (exists, verification pending), **TESTED** (verified within stated test scope), or **BLOCKED** (cannot proceed; record the concrete reason). Approval pending is a planning gate, not evidence of a technical blocker.
- Never record unverified claims as facts. Separate specification requirements, observations, assumptions, recommendations, and user-approved decisions. Record test scope and results; never infer production readiness from a passing test.
- Never store passwords, API keys, tokens, or other secrets in project memory or logs.
- Preserve valuable previous decisions and chronological history. Explain corrections and superseded decisions rather than silently overwriting them.
- Never begin the next development milestone without explicit user approval. Record the approved scope; documentation work does not imply implementation approval.
- Explain important engineering decisions and technical terms so the user can understand, debug, test, and maintain ResQ independently. Do not assume understanding merely because AI generated code.
