# System patterns — durpalla-driver

## Architecture & Conventions

- Stack: Native Android (Kotlin, Jetpack Compose, Gradle Kotlin DSL).
- Follow all repository rules:
- `.cursor/rules/00-token-saving.mdc` / `.agents/rules/00-token-saving.md`
- `.cursor/rules/05-memory-bank.mdc` / `.agents/rules/05-memory-bank.md`
- `.cursor/rules/10-project-context.mdc` / `.agents/rules/10-project-context.md`
- `.cursor/rules/20-kotlin-compose.mdc` / `.agents/rules/20-kotlin-compose.md`
- `.cursor/rules/pull-remote-before-changes.mdc` / `.agents/rules/pull-remote-before-changes.md`
- Minimize token usage: read ≤5 files / ≤500 lines per turn; make minimal surgical edits.

