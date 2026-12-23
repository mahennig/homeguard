# Architecture

## Overview

```mermaid
flowchart LR
  subgraph HOME["Site A – trusted"]
    NAS["NAS<br/>container host"]
    HUB["homeguard hub<br/>Quarkus + PostgreSQL"]
    FB["Router<br/>e.g. FRITZ!Box"]
    NAS --- HUB
  end

  subgraph AWAY["Site B – untrusted"]
    PC["PC<br/>osquery + agent"]
  end

  subgraph EXT["External"]
    WD["Watchdog<br/>GitHub Actions (private)"]
    HC["Heartbeat service"]
    CT["Canary tokens"]
    APIs["GitHub · Cloudflare · Tailscale<br/>HIBP · crt.sh · RDAP · DNS"]
    WEB["Websites"]
    MAIL["Main inbox"]
  end

  PC -- "report over VPN" --> HUB
  HUB -- "TR-064" --> FB
  NAS -- "syslog" --> HUB
  HUB -- "read-only tokens" --> APIs
  HUB -- "HTTPS" --> WEB
  HUB -- "heartbeat every 15 min" --> HC
  HUB -- "SMTP (alert account)" --> MAIL
  WD -- "port scan of home IP, website checks" --> HOME
  WD -- "workflow failure → email" --> MAIL
  HC -- "missing heartbeat → email" --> MAIL
  CT -- "canary triggered → email" --> MAIL
```

Three paths lead to the inbox, and two of them (heartbeat, canary) keep working even when the hub's host is compromised or offline. The watchdog checks from outside what the hub cannot see from inside.

## Components

### 1. Hub

- **Stack:** Java 21, Quarkus (REST, REST Client, Scheduler, Hibernate ORM Panache, Flyway, Mailer, Qute, SmallRye Health), PostgreSQL.
- **Build:** Gradle multi-project (Kotlin DSL): `core`, `plugins:*`, `app`. All versions in `gradle/libs.versions.toml`; the wrapper is committed and validated in CI.
- **Libraries:** dnsjava (DNS), jsoup (HTML and script sources). LAN scans are plain TCP connects from Java, no nmap binary needed.
- **Image:** multi-arch (`amd64`, `arm64`), built with Quarkus' Jib container-image extension, published to GHCR with versioned releases.
- **Memory budget:** at most 512 MB for the hub. If that is too tight: Quarkus native image.
- **UI:** Qute dashboard bound to `127.0.0.1`, exposed only over the VPN. No port on the router.
  - Default: `tailscale serve` at `<nas>.<tailnet>.ts.net`.
  - Optional custom domain (ADR-9): reverse proxy (Caddy) in the compose project, reachable only through the VPN, certificate via DNS-01, e.g. `homeguard.example.com` → A record pointing to `100.x.y.z`, DNS only.
  - Optional public access (opt-in): outbound tunnel (e.g. Cloudflare Tunnel) plus an access gate (e.g. Cloudflare Access with a passkey) and the dashboard's own login. Write actions in the dashboard then only work from the VPN.

### 2. Watchdog (GitHub Actions)

- This repo provides a **reusable workflow** (`.github/workflows/watchdog.yml`, `on: workflow_call`).
- Each user calls it on a schedule from **their own private repo**. Reason: Actions logs of public repos are public and would expose the IP and scan results.
- **Port scan of the home connection:** nmap top 1000 TCP ports against the current public IPv4. Recommended target state: **no open port** (an overlay VPN such as Tailscale needs no port forwarding). Any deviation → the workflow fails → GitHub sends an email.
- **Public IP:** the hub reads it from the router and writes it to the repo variable `HOME_PUBLIC_IP` in the private watchdog repo. This is the only write token in the system (ADR-1).
- **IPv6:** GitHub runners can't reliably scan IPv6. The hub therefore checks IPv6 port openings directly on the router (`net.fritz.ipv6-exposure`).
- **Redundant website checks:** TLS expiry, HTTPS status and redirect; content hashing to follow. Independent of the hub.
- **Optional:** join the VPN with the Tailscale GitHub Action and an ephemeral key, report results to the hub and check its `/q/health`.

### 3. PC agent

- osquery is installed; the agent is a PowerShell script in Windows Task Scheduler, running every 6 hours and at logon.
- It runs the queries in `agent/queries.json` with `osqueryi --json` and sends them over HTTPS through the VPN to `/api/agent/report`. Installation: `agent/install.ps1`.
- Authentication: a random device token per PC, encrypted with DPAPI (LocalMachine) in `%ProgramData%\homeguard`, folder readable only by SYSTEM and Administrators; the hub only knows its SHA-256 hash.
- PC offline (travel): no alert as long as the last report is younger than the configured limit (default 7 days).
- Later: osquery's built-in TLS logger, with the hub implementing the enroll, config and log endpoints.

### 4. Heartbeat

The hub pings an external heartbeat service (e.g. healthchecks.io) every 15 minutes. If the ping stops, the service raises an alert. That way a stopped or tampered hub gets noticed.

### 5. Canaries

Canary tokens (e.g. from canarytokens.org) that alert your inbox **directly**, without the hub, are recommended:

| Canary type | Typical location | Triggers on |
|---|---|---|
| Office document | NAS share, documents folder | opening the file |
| Cloud access key | private repo, backup folder | use of the key |
| DNS token in a text file | developer folder | resolving the hostname |

**Never put the names and locations of your canaries in a public repo.** The inventory only records how many canaries exist and when they were last tested.

## Data model

```
Asset          id, key, area, type, name, attributes(jsonb), active
CheckRun       id, checkId, assetId, startedAt, durationMs, outcome(OK|ERROR), error
PostureResult  id, checkRunId, status(PASS|WARN|FAIL|UNKNOWN), message, fixHint
Snapshot       id, checkRunId?, checkId, assetId, createdAt, contentHash, content(jsonb)
Baseline       id, checkId, assetId, snapshotId, acceptedAt, acceptedBy(USER|CORRELATION|SYSTEM)
Finding        id, checkId, assetId, severity, title, details(jsonb), fixHint,
               status(OPEN|ACKNOWLEDGED|EXPECTED|RESOLVED), snapshotHash, firstSeen, lastSeen,
               notifiedAt, resolvedAt
AgentDevice    id, name, tokenHash, lastReportAt, lastReport(jsonb)
```

- Assets are mirrored from the inventory on startup (key e.g. `website:example.com`); removed ones become inactive.
- A snapshot is stored only when it differs from the baseline, so the table grows with changes, not with runs. It outlives the check run it came from (retention).
- At most one active (`OPEN` or `ACKNOWLEDGED`) finding per check and asset, enforced by a partial unique index.
- `SYSTEM` accepts the first baseline and pure removals for checks that only alert on additions.

## Plugin interface

```java
public interface Check {
    String id();                 // e.g. "web.tls.expiry"
    Area area();                 // NAS, NETWORK, PC, WEBSITE, ACCOUNT
    Kind kind();                 // POSTURE or DETECT
    String defaultSchedule();    // cron expression, can be overridden in the inventory
    Severity defaultSeverity();  // can be overridden in the inventory
    boolean appliesTo(Asset asset);
    CheckOutcome run(Asset asset, CheckContext ctx);
}

public interface AlertChannel {
    String type();               // "mail", later "telegram", "ntfy"
    void send(Alert alert);
}

// POSTURE → CheckOutcome.posture(status, message, fixHint)
// DETECT  → CheckOutcome.snapshot(normalizedJson)
```

- A plugin is a Gradle subproject (`plugins:<name>`) with `@ApplicationScoped` beans implementing `Check` or `AlertChannel`.
- Plugins and individual checks are enabled through the inventory (see [CONFIGURATION.md](CONFIGURATION.md)).
- `CheckContext` provides an HTTP client, the secrets referenced in the inventory, a clock and a logger.
- Snapshots are **normalized** (sorted, volatile fields removed) so that diffs only show real changes.

## Baseline, diff and change correlation

1. First run of a DETECT check: the snapshot becomes the baseline, no finding.
2. Later runs: same hash → nothing. Different hash → structured JSON diff → finding.
3. **Correlation before alerting**, so your own changes don't cause noise:
   - Website content changed and a deploy workflow succeeded in the linked repo shortly before → `EXPECTED`, the baseline is accepted automatically.
   - DNS changed and the Cloudflare audit log shows a change by your own account → `EXPECTED`.
   - No correlation source (e.g. manual FTP upload) → finding with an "Expected, accept baseline" link that only works over the VPN.
4. An open finding is not reported again; repeats only update `lastSeen`.
5. In the dashboard a person can accept a change as the new baseline (`USER`), acknowledge the finding, or close it. Any further change reopens an acknowledged finding.

## Architecture decisions (ADRs)

| # | Decision | Reason |
|---|---|---|
| ADR-1 | **Read-only towards all target systems.** Only exception: the token that sets `HOME_PUBLIC_IP` in the private watchdog repo ("Variables: write" on that one repo only). | A compromised hub must not be able to change anything. |
| ADR-2 | **No NAS admin credentials in the hub.** NAS posture comes from syslog, a LAN exposure scan and a quarterly checklist. | DSM has no true read-only admin; admin credentials on the monitored system would be a master key. |
| ADR-3 | **External watchdog outside the host.** | The hub can't see itself from outside and can lie once compromised. |
| ADR-4 | **Website integrity via public HTTPS, not via hosting credentials.** | No FTP or hosting credentials in the hub. It checks what visitors actually get. |
| ADR-5 | **Separate sender account for alerts.** | The main inbox is the most valuable account; its credentials never sit on the hub. |
| ADR-6 | **No auto-fix.** | Fixes need write access, which contradicts ADR-1; false alarms must never break anything. |
| ADR-7 | **Public code, private configuration.** Public `homeguard`, private config repo, private watchdog repo. | The project can be shared without exposing your own network. |
| ADR-8 | **Sites have a trust level.** LANs with `trusted: false` are treated as hostile. | Third-party or ISP routers are out of your control; devices there rely only on the VPN and the host firewall. |
| ADR-9 | **Custom dashboard domain is VPN-only.** DNS record points to the VPN IP (e.g. Tailscale `100.x`), certificate via DNS-01 challenge as a **wildcard**. Public access (tunnel + access gate) only as an opt-in; actions stay VPN-only. | The dashboard lists every weakness and is the most valuable target. A wildcard keeps the subdomain name out of CT logs. |

## Protecting the hub itself

| Risk | Measure |
|---|---|
| Container escape | non-root user, `read_only: true`, `cap_drop: [ALL]` (LAN scans are TCP connect scans and need no raw sockets), `no-new-privileges`, **no** Docker socket |
| Token theft | all tokens read-only and with an expiry date, only as Docker secrets or in `hub.env` with mode `600`; the hub container never sees `.env` with the DNS edit token for Caddy |
| Dashboard access | VPN only, plus a VPN ACL: your own devices only |
| Forged actions (another website open in the same browser) | actions need `Sec-Fetch-Site: same-origin`, pages cannot be framed, no JavaScript (strict CSP) |
| Accepting something unseen | an action applies only to the snapshot shown on the page; if the finding has changed since, nothing happens |
| Manipulated results | watchdog and heartbeat are independent; canary alerts bypass the hub |
| Data loss | database volume in the regular backup |
| Supply chain | Dependabot, CodeQL, Gradle wrapper validation, signed releases, image digest pinned in `compose.yaml` |

### Tokens (least privilege)

| Service | Token | Permissions |
|---|---|---|
| GitHub | fine-grained PAT | read-only: Administration, Metadata, Webhooks, Actions, Secrets (names only) on all your repos |
| GitHub (watchdog) | fine-grained PAT | Variables: write, private watchdog repo only |
| Cloudflare | API token | Zone, Zone Settings, DNS, Transform Rules: Read, your zones only; Account Settings: Read (audit log) |
| Cloudflare (optional, ADR-9) | API token for Caddy | DNS: Edit, one zone only; belongs to the reverse proxy, not the hub |
| Tailscale | OAuth client | `devices:core:read`, `policy_file:read`, `feature_settings:read` |
| HIBP | API key | paid subscription |
| FRITZ!Box | dedicated user | TR-064 only, no access from the internet |
| SMTP | app password | alert account, sending only |

## Deployment (Synology example)

```
/volume1/docker/homeguard/
├── compose.yaml            # hub + postgres (+ optional caddy), image from GHCR
├── .env                    # compose settings, database password, Caddy's DNS token; mode 600
├── hub.env                 # the hub's secrets, mode 600
├── config/inventory.yaml   # from the private config repo
└── data/postgres/
```

- Create a Container Manager project from `compose.yaml`.
- Dedicated DSM user `homeguard` without admin rights, with access to this folder only.
- Log Center → log sending to `127.0.0.1:5514/TCP` (the hub's syslog receiver).
- Expose the dashboard only inside the tailnet:
  - Default: `tailscale serve --bg http://127.0.0.1:8080` → `https://<nas>.<tailnet>.ts.net`
  - Custom domain (ADR-9): `docker compose --profile vpn-domain up -d`, then `tailscale serve --bg --tcp 443 tcp://127.0.0.1:8443`; Caddy terminates TLS with the wildcard certificate. Check the syntax for your Tailscale version.
- Templates: `deploy/compose.yaml`, `deploy/Caddyfile`, `deploy/Dockerfile.caddy`, `deploy/.env.example`, `deploy/hub.env.example`.
