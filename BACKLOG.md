# Backlog

Format: story with acceptance criteria (AC). Order within a phase is the recommended implementation order.

## Phase 0 – Hardening (manual)

- **H-1** Work through `HARDENING.md` sections 1–3.
  AC: all items ticked; an external port scan (e.g. from a phone hotspot) shows no open port on the home connection.
- **H-2** Set up the alert account, a healthchecks.io account and canary tokens.
  AC: a test email from the alert account arrives in the main inbox; every canary triggered once and its email received.

## Phase 1 – MVP

### E0 Repo hygiene (public repo)
- **E0-1** Secret scanning + push protection, Dependabot, CodeQL, branch ruleset on `main`, gitleaks pre-commit hook, `SECURITY.md`. *(CI files done; GitHub settings manual.)*
  AC: a test commit with a fake token is blocked locally by gitleaks and on GitHub by push protection.
- **E0-2** Release pipeline: multi-arch image (`amd64`, `arm64`) to GHCR via Quarkus' Jib extension, signed, on tag `v*`. *(Done: `.github/workflows/release.yml`, keyless cosign.)*

### E1 Hub skeleton
- **E1-1** Quarkus project as a Gradle multi-project build (Kotlin DSL): `core`, `plugins:*`, `app`; versions in `gradle/libs.versions.toml`; Gradle wrapper committed; enable the `gradle` ecosystem in `.github/dependabot.yml`. *(Done.)*
  AC: `./gradlew build` green locally and in CI (wrapper validation included); `/q/health` responds.
- **E1-2** Load the inventory from `config/inventory.yaml`, validate against `config/inventory.schema.json` on startup, secrets only via `${ENV}` references. *(Done.)*
  AC: invalid inventory → startup stops with a clear message (path + expected type); a plain-text secret is rejected; secrets never appear in logs.
- **E1-2b** Plugin activation and overrides (`plugins.enabled`, `checks`, asset overrides, wildcards) as described in CONFIGURATION.md. *(Done.)*
  AC: tests cover the precedence order; a disabled check is never scheduled.
- **E1-3** Data model and Flyway migrations (see ARCHITECTURE.md). *(Done; PostgreSQL integration tests run in CI, not yet locally.)*
  AC: tests run against PostgreSQL via Testcontainers.
- **E1-4** Check engine: `Check` interface, a schedule per check, 60 s timeout; a failing check never stops the others. *(Done; PostgreSQL integration tests run in CI, not yet locally.)*
  AC: a deliberately broken check produces `CheckRun.outcome=ERROR` while the others keep running.
- **E1-5** Baseline/diff: normalization, hash, structured JSON diff, finding lifecycle. *(Done; PostgreSQL integration tests run in CI, not yet locally.)*
  AC: first run → baseline, no finding. Change → exactly one finding. Repeat → no second finding, `lastSeen` updated.

### E2 Alerting
- **E2-0** `AlertChannel` interface and routing by severity (`immediate`, `daily`, `weekly`, `off`). *(Done; PostgreSQL integration tests run in CI, not yet locally.)*
- **E2-1** Email channel via the alert account's SMTP, Qute templates for immediate alert, daily digest and weekly report. *(Done.)*
  AC: CRITICAL arrives in the inbox within 2 min of detection; subject starts with `[homeguard][CRITICAL]` for mail filters.
- **E2-2** Daily digest and weekly report at the configured times; an empty digest is not sent. *(Done; PostgreSQL integration tests run in CI, not yet locally.)*
  AC: the weekly report lists open findings per area, `EXPECTED` changes and failed checks.
- **E2-3** Heartbeat to healthchecks.io every 15 min. *(Done.)*
  AC: stop the hub → email from healthchecks.io within 45 min at the latest.

### E3 Website plugin
- **E3-1** `web.tls.expiry`, `web.tls.config`, `web.https-redirect`, `web.uptime`. *(Done.)*
- **E3-2** `web.headers` with a fix hint per hosting type (CDN transform rule vs. `.htaccess` on shared hosting). *(Done.)*
- **E3-3** `web.content` and `web.script-sources` via an HTTPS crawl of the configured paths. *(Done.)*
  AC: a manually inserted `<script src="https://evil.example">` on a test page → CRITICAL finding.
- **E3-4** `dns.records`, `dns.email-auth`, `dns.caa`, queried through two resolvers (1.1.1.1, 9.9.9.9). *(Done.)*
- **E3-5** `ct.new-certs` via crt.sh; `domain.expiry`, `domain.lock`, `domain.nameservers` via RDAP. *(Done.)*
- **E3-6** Deploy correlation: `web.content` diff + successful deploy workflow in the linked repo within 30 min → `EXPECTED`. *(Done; PostgreSQL integration tests run in CI, not yet locally.)*
  AC: a normal deploy through GitHub Actions raises no alert, only an entry in the weekly report.

### E4 Watchdog
- **E4-1** Watchdog with schedule, nmap top 1000 TCP against `HOME_PUBLIC_IP`, implemented as a reusable workflow (`workflow_call`) in this repo and called from a private repo. *(Done.)*
  AC: an open test port → workflow red → GitHub email.
- **E4-2** `net.fritz.public-ip` in the hub: read the public IP via TR-064 and update the repo variable when it changes. *(Done.)*
- **E4-3** Redundant website checks in the watchdog. *(Done: TLS, HTTPS status, redirect, content hash against `vars.CONTENT_HASHES`.)*

## Phase 2 – Accounts, router, NAS

### E5 Account plugin
- **E5-1** GitHub: `gh.ssh-keys`, `gh.deploy-keys`, `gh.webhooks`, `gh.collaborators`, `gh.actions-secrets`, `gh.rulesets`, `gh.repo-security`. *(Done; tested against a mocked API, not yet against GitHub.)*
  AC: a new deploy key in a test repo → CRITICAL within one run.
- **E5-2** gitleaks as a watchdog job across all your repos.
- **E5-3** Cloudflare: `cf.dns`, `cf.settings`, `cf.audit` (filter: actions not made by your own account). *(Done; tested against a mocked API, not yet against Cloudflare. The DNS correlation from ARCHITECTURE.md is still open.)*
- **E5-4** Tailscale: `ts.devices`, `ts.key-expiry`, `ts.acl`, `ts.device-approval`. *(Done; tested against a mocked API, not yet against Tailscale.)*
- **E5-5** HIBP: `acc.hibp` for all addresses in the inventory, at most one run per day. *(Done; tested against a mocked API, not yet against HIBP.)*
- **E5-6** Manual quarterly checklists (`acc.manual-review`, `nas.manual-review`): shown in the weekly report, confirmed via a link in the dashboard.

### E6 FRITZ!Box plugin (TR-064)
- **E6-1** TR-064 client (SOAP over HTTP digest auth) with a dedicated user.
- **E6-2** `net.fritz.firmware`, `net.fritz.port-forwards`, `net.fritz.ipv6-exposure`, `net.fritz.upnp`, `net.fritz.remote-access`.
- **E6-3** `net.fritz.hosts`: host list as a snapshot; known devices can be named in the inventory.
  AC: a new phone on the Wi-Fi → HIGH finding with MAC and hostname; "known device" via a dashboard link.

### E7 NAS plugin
- **E7-1** Syslog receiver (TCP 5514, `127.0.0.1` only), parser for DSM log formats.
- **E7-2** Rules: `nas.login.foreign-ip`, `nas.login.failures`, `nas.user-created`, `nas.package-change`, `nas.backup.age`, `nas.snapshot.age`.
  AC: provoked failed logins → HIGH finding.
- **E7-3** `nas.exposure-lan`: port scan from the hub against the NAS's LAN IP, expected ports from the inventory. *(Done with TCP connects instead of nmap; not yet tested against a NAS.)*

## Phase 3 – PC, untrusted networks, dashboard

### E8 Windows agent
- **E8-1** Endpoint `POST /api/agent/report` with a device token (stored hashed). *(Done.)*
- **E8-2** `agent/queries.json` and the PowerShell agent; installation by script including Task Scheduler. *(Done; CI installs and runs it on Windows against a test hub, not yet tested on a real PC.)*
  AC: the report arrives over Tailscale, also from a site with `trusted: false`.
- **E8-3** `pc.*` checks as listed in CHECKS.md. *(Done; tested with sample reports, not yet with a real PC.)*
  AC: a new local admin for testing → CRITICAL.
- **E8-4** `net.untrusted.hosts` from `arp_cache`, only when the PC is on a network with `trusted: false` (detected via the gateway MAC).

### E9 Dashboard and score
- **E9-1** Overview: score 0–100 per area (weighted posture results), open findings, latest runs. *(Done; shows failed latest runs.)*
- **E9-2** Finding actions: acknowledge, mark as expected (accept baseline), close. *(Done.)*
  AC: accepting a change raises no finding on the next run; a change that arrived after the page was loaded is not accepted along with it; a request from another website is rejected.
- **E9-3** Score trend in the weekly report.
- **E9-4** Dashboard on a custom domain (ADR-9): Caddy in the compose project, `dashboard.mode: vpn-domain`, wildcard certificate via DNS-01. *(Templates in `deploy/`, not yet tested.)*
  AC: the domain opens the dashboard only with the VPN on; no connection without it; the subdomain does not appear on crt.sh.
- **E9-5** Optional `dashboard.mode: public` with tunnel and access gate.
  AC: no access without login; "accept baseline" and other actions return `403` outside the VPN.

## Phase 4 – Optional

- **E10-1** AI summary of the weekly report (Claude API), using pseudonymized data only (no IPs, MACs or hostnames).
- **E10-2** osquery TLS server in the hub instead of the PowerShell agent.
- **E10-3** Blog series: threat model, architecture, lessons learned.
- **E10-4** Public release: example inventory, plugin guide, demo setup.
