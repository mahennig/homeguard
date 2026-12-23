# homeguard

A self-hosted security hub for private setups with more than one location.
homeguard checks two things across every area:

- **Posture:** Is everything hardened the way it should be? Each check returns `PASS` / `WARN` / `FAIL` plus a concrete fix hint.
- **Detect:** Has something changed that didn't come from you? Snapshot → compare with the accepted baseline → finding → alert.

> Status: the hub runs its checks and sends alerts in tests and dev mode; there is no release yet (see [Status](#status)).

## Goals

1. **One place for everything:** NAS, network, PCs, websites and online accounts in one report.
2. **Alert only when it matters:** critical findings right away, everything else in a daily digest or weekly report.
3. **Read-only by design:** homeguard never changes target systems. Whoever compromises the hub only gets read tokens.
4. **Survives a compromised host:** an external watchdog and a heartbeat notice when the hub goes down or is tampered with.
5. **Configurable, not hard-wired:** your setup lives entirely in a private `inventory.yaml`. Plugins and checks can be switched on and off; severity and schedules can be overridden.

## Non-goals

- Not an EDR, IDS or antivirus. homeguard checks that the protection you already have is switched on.
- No automatic remediation. A human applies every fix, using the hint in the finding.
- Not a replacement for backups.

## Supported assets

| Area | Plugin | Source |
|---|---|---|
| NAS | Synology DSM | Syslog, LAN exposure scan, checklists (no admin credentials) |
| Network | FRITZ!Box, unmanaged routers | TR-064 API, or ARP data from the PC agent |
| VPN / overlay | Tailscale | Tailscale API |
| PCs | Windows (others possible via osquery) | osquery agent |
| Websites | any HTTPS site, static or GitHub Pages, optionally behind Cloudflare | HTTPS, DNS, RDAP, Certificate Transparency logs |
| Accounts | GitHub, Cloudflare, Have I Been Pwned, manual checklists for everything without an API | the respective APIs |

## Components

| Component | Runs on | Job |
|---|---|---|
| **Hub** | NAS or home server (container) | scheduler, checks, baseline/diff, findings, alerts, dashboard (VPN only) |
| **Watchdog** | GitHub Actions in a **private** repo | outside-in view: port scan of the home connection, website checks, independent of the hub |
| **PC agent** | Windows (Task Scheduler) | osquery queries → report to the hub over the VPN |
| **Heartbeat** | healthchecks.io or similar | alert when the hub stops reporting |
| **Canaries** | NAS, PC, repos | canary tokens that alert directly, without the hub |

Details: [ARCHITECTURE.md](ARCHITECTURE.md)

## Alerting

| Severity | Delivery | Examples |
|---|---|---|
| `CRITICAL` | immediately | open port on the home connection, new VPN device, new NAS admin, website content changed without a deploy |
| `HIGH` | daily digest | new certificate in CT logs, unknown device on the LAN, address found in a breach, disk encryption off |
| `MEDIUM` / `LOW` | weekly report | missing security headers, firmware update available, token about to expire |

Channels are plugins: email (SMTP) first, later e.g. Telegram or ntfy.

## Documents

| File | Contents |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | components, data model, plugin interface, decisions (ADRs), protecting the hub itself |
| [CONFIGURATION.md](CONFIGURATION.md) | structure of `inventory.yaml`, overrides, secrets, public vs. private repos |
| [CHECKS.md](CHECKS.md) | catalog of all checks with ID, type, source, severity, phase |
| [HARDENING.md](HARDENING.md) | generic hardening checklist that comes before monitoring |
| [BACKLOG.md](BACKLOG.md) | epics and stories with acceptance criteria |
| [SECURITY.md](SECURITY.md) | how to report vulnerabilities |
| [config/inventory.example.yaml](config/inventory.example.yaml) | example inventory |

## Status

| Area | Status |
|---|---|
| Specification (architecture, checks, configuration, backlog) | done |
| Inventory schema + validator (`config/inventory.schema.json`, `tools/validate_inventory.py`) | done, runs in CI |
| Watchdog as a reusable workflow (port scan, TLS, HTTPS, content hash) | done |
| Repo security: CI, CodeQL, Dependabot, gitleaks, Gradle wrapper validation | done; GitHub settings are manual (see below) |
| Deployment templates (`deploy/`) incl. Caddy for a custom domain | draft, not yet tested on a NAS |
| Windows agent (`agent/`) | installed and run on Windows in CI against a test hub, not yet on a real PC |
| Hub (Quarkus, Gradle): engine, findings, mail alerts, website/DNS/CT/domain checks, public IP sync | Phase 1 (E1–E4) implemented; PostgreSQL integration tests and app start (dev mode) verified locally |
| Plugins for GitHub, Cloudflare, Tailscale, HIBP, Windows PCs and NAS port exposure (parts of Phase 2 and 3) | implemented and tested with mocked sources; not yet run against real accounts or devices |
| Dashboard: score per area, open findings, accept / acknowledge / close | done, covered by integration tests; score trend (E9-3) open |
| Release images (GHCR, amd64/arm64, cosign) | done, runs on tag `v*` |

**Enable once in the repo settings:** secret scanning + push protection, Dependabot alerts, private vulnerability reporting, a branch ruleset for `main`. Locally: `pip install pre-commit && pre-commit install`.

## Build

The hub is a Gradle multi-project build (Kotlin DSL, version catalog in `gradle/libs.versions.toml`): `core` (check API, engine), `plugins:*` (checks and alert channels), `app` (the Quarkus application). It needs JDK 21 or newer; the bytecode level is fixed at 21.

```bash
./gradlew build                 # compile and test; tests that need Docker run only where Docker is available
./gradlew :app:quarkusDev       # dev mode on http://127.0.0.1:8080, PostgreSQL via Quarkus Dev Services (Docker)
```

Health: `http://127.0.0.1:8080/q/health`. The Gradle wrapper is committed and validated in CI.

## Repository layout

```
.github/workflows/   ci.yml, codeql.yml, watchdog.yml (reusable)
agent/               Windows agent: install.ps1, homeguard-agent.ps1, queries.json
config/              inventory.schema.json, inventory.example.yaml
deploy/              compose.yaml, Caddyfile, Dockerfile.caddy, .env.example, hub.env.example
examples/            watchdog-caller.yml for your private watchdog repo
tools/               validate_inventory.py
core/                check API, inventory, engine, baseline/diff, alert routing
plugins/             one Gradle subproject per plugin
app/                 Quarkus application: persistence, scheduling, mail templates, dashboard
```

## Important: what does not belong in this repo

Your `inventory.yaml`, secrets, the names and locations of your canaries, and watchdog runs against your own IP belong in **private** repos. Actions logs of public repos are public. See [CONFIGURATION.md](CONFIGURATION.md#public-vs-private).

## License

Apache License 2.0
