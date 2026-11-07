# ResQ working instructions

- Read `AGENTS.md` and `CODEX.md` at the start of every new task and after context compaction to restore standing rules, progress, decisions, and outstanding work. Check memory claims against current files when relevant.
- Apply these rules automatically throughout this project and future tasks in this chat until the user explicitly changes them. Do not repeat routine rule reminders in every response; mention them only when needed to explain a relevant limitation, issue, or required approval.
- Treat `ResQ_Project_Specification_Updated.md` as the primary project specification. Flag conflicts or proposed departures explicitly; do not silently change the stack or architecture.
- Update `CODEX.md` at the end of every task, including analysis-only tasks, whenever meaningful new information is established.
- Record completed work, important technical decisions and their reasoning, files modified, dependency and environment changes, database changes, tests and evidence, errors, unresolved issues, and the next recommended step. State when relevant categories had no changes or were not verified.
- Label functionality clearly: **PLANNED** (proposed), **IN PROGRESS** (started but incomplete), **IMPLEMENTED** (exists, verification pending), **TESTED** (verified within stated test scope), or **BLOCKED** (cannot proceed; record the concrete reason). Approval pending is a planning gate, not evidence of a technical blocker.
- Never record unverified claims as facts. Separate specification requirements, observations, assumptions, recommendations, and user-approved decisions. Record test scope and results; never infer production readiness from a passing test.
- Never store passwords, API keys, tokens, or other secrets in project memory or logs.
- Preserve valuable previous decisions and chronological history. Explain corrections and superseded decisions rather than silently overwriting them.
- Never begin the next development milestone without explicit user approval. Record the approved scope; documentation work does not imply implementation approval.
- Explain important engineering decisions and technical terms so the user can understand, debug, test, and maintain ResQ independently. Do not assume understanding merely because AI generated code.

## Credential privacy and operational safety

- Do not open, read, search, print, modify, or inspect private `.env` files (including the Desktop file), credential files, private certificate files, or other secret-bearing files. The explicitly public placeholder `.env.example` is allowed. Keep searches/diffs scoped to safe project files; do not sweep private files into output.
- Do not inspect/print private environment values or execute commands that load credentials. The user performs credential loading and live connection diagnostics manually unless they explicitly change these restrictions. Never hardcode credentials, record credential-bearing URLs, or expose raw database/TLS exceptions, hostnames, identities, or stack traces. Use fixed safe diagnostic categories; retain causes internally.
- Do not connect to Supabase, access live databases, run migrations, or create/alter/delete database objects or data without explicit authorization for those operations. Approval to prepare implementation/tests does not itself authorize live database access or private-file inspection. Agree isolated test scope and safe cleanup before database writes; never use an unapproved substitute database.
- Preserve certificate and hostname verification (`sslmode=verify-full`); do not introduce non-validating factories or weaker TLS as a workaround. Do not install system software/certificates, change global settings, start services/containers, or enable paid services without authorization; review costs first.
- Keep edits within the approved task/batch. Avoid unrelated cleanup, features, dependencies, and infrastructure changes. Do not stage, commit, push, deploy, or rewrite Git history without permission; preserve existing staged/uncommitted work.

## Approved implementation batches

- Develop in structured, explicitly approved batches. Record the scope and complete all related tasks within it; do not start work outside that scope or begin the next batch without approval.
- At the start of each batch, read this file, `CODEX.md`, and the primary specification, then inspect the existing code before implementing changes.
- Keep changes modular, minimal, and maintainable. Write meaningful tests alongside implementation, run all tests that do not require unavailable infrastructure, and fix confirmed defects within the approved scope.
- Update `CODEX.md` with implementation details, decisions, actual test results, errors, blockers, and remaining work at batch completion.
- End each batch with a concise engineering report covering tasks completed, files created/modified, architecture decisions, component interactions, test passes/failures/blockers, learning points, and the recommended next batch.
- Current stack: Java 25, Spring Boot 4.1.2, Maven, Supabase Free hosted PostgreSQL, JPA/Hibernate, and Flyway. No Java 21 target and no Docker, WSL, Linux, or local PostgreSQL in the current development setup. Retain superseded setup/test history with clear labels.
- Approved phase order: (1) Supabase persistence/idempotent submission APIs, (2) reliable ResQ core engine, (3) Razorpay Test Mode webhooks, (4) actual email delivery, (5) React + TypeScript monitoring dashboard, (6) secure Google Cloud deployment with cost review, (7) Google Cloud Workflows orchestration. These plans do not authorize implementation of the next phase.
- ResQ owns individual job execution/retries/recovery; Google Cloud Workflows owns orchestration across services. Avoid competing retry ownership and duplicate external effects. Use only Razorpay Test Mode during development; never process real payments.
- Verify database/test claims only within demonstrated scope; distinguish user-provided manual evidence from agent-run tests. Passing SELECT 1 does not verify JPA, migrations, durable storage, or production readiness.
- Ask for approval before a major architectural decision or destructive operation; routine decisions and offline work within approved scope may proceed with explanation.
