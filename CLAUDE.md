# CLAUDE.md – rules for homeguard

## Context
Self-hosted security hub; see README.md and ARCHITECTURE.md. Work through BACKLOG.md story by story, one story per branch.

## Stack
- Java 21, Quarkus
- Gradle multi-project build with Kotlin DSL (`core`, `plugins:*`, `app`), dependency versions only in `gradle/libs.versions.toml`, Gradle wrapper committed
- PostgreSQL with Flyway; tests with Testcontainers or Quarkus Dev Services
- Qute for emails and the dashboard

## Hard rules
1. **Read-only:** no code may change target systems. The only exception is `net.fritz.public-ip` (sets `HOME_PUBLIC_IP`). Ask before adding any other write access.
2. **No secrets in the repo:** `config/inventory.yaml`, `.env` and everything under `secrets/` are in `.gitignore`. Never log secrets, not even at debug level.
3. **No DSM admin credentials** in code or examples (ADR-2).
4. **No auto-fix** (ADR-6). Checks only return status, diff and a fix hint.
5. Every new check gets an entry in CHECKS.md and at least one test with a mocked source (WireMock or similar).
6. External calls use timeouts, retry with backoff and respect rate limits (crt.sh, HIBP, GitHub).
7. Normalize snapshots: sort, remove timestamps and other volatile fields.

## Conventions
- Check IDs: `<area>.<topic>[.<detail>]`, e.g. `web.tls.expiry`.
- Package structure: `com.markushennig.homeguard.<module>`.
- Commits: Conventional Commits; the commit author is the maintainer via the local git config.
- Language: everything in English (code, comments, docs, commit messages).

## Testing
- `./gradlew build` must be green before a story counts as done.
- No tests against real assets; integration tests only against containers or mocks.
