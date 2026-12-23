# Configuration

Everything that makes up a specific setup lives in **one** file: `config/inventory.yaml`. The code makes no assumptions about your devices, domains or accounts.

## Principles

- **One inventory, validated by a schema.** `config/inventory.schema.json` describes every field. The hub validates the inventory on startup and stops with a clear message if something is wrong. You can run the same check yourself: `python tools/validate_inventory.py config/inventory.yaml`. With the line `# yaml-language-server: $schema=./inventory.schema.json` you get autocompletion in VS Code or IntelliJ.
- **Secrets only as references.** Values like `${SMTP_PASSWORD}` are read at runtime from environment variables or Docker secrets. The validator rejects plain-text secrets.
- **Everything can be switched.** Plugins, individual checks, severity, schedules and alert routing can all be overridden.

## Structure

| Section | Purpose |
|---|---|
| `version` | Schema version, currently `1` |
| `owner` | Time zone for schedules and reports |
| `alerts` | Channels, routing by severity, digest times, heartbeat |
| `dashboard` | How the dashboard is reached: VPN name, custom domain or public (opt-in) |
| `plugins` | Which plugins are enabled |
| `checks` | Global overrides per check ID (wildcards allowed, e.g. `web.*`) |
| `sites` | Locations with LAN, trust level and router |
| `vpn` | Overlay VPN (e.g. Tailscale), including expected devices |
| `nas`, `pcs`, `websites` | Assets; each asset can have its own `checks` overrides |
| `accounts` | Online accounts, API tokens, email addresses for breach checks, manual checklists |
| `canaries` | Only the count and the date of the last test, no names or locations |

A complete example is in [config/inventory.example.yaml](config/inventory.example.yaml).

## Overrides and precedence

From highest to lowest:

1. Override on the asset (`websites[].checks`)
2. Global override with the exact ID (`checks."web.headers"`)
3. Global override with a wildcard (`checks."web.*"`)
4. Plugin default

Possible fields per override: `enabled`, `severity`, `schedule`, plus check-specific parameters (e.g. `warn_days` for `web.tls.expiry`).

```yaml
checks:
  "dns.caa":        { enabled: false }
  "web.headers":    { severity: LOW }
  "ct.new-certs":   { schedule: "0 */6 * * *" }

websites:
  - domain: shop.example.org
    checks:
      "web.content": { severity: CRITICAL }
      "web.tls.expiry": { warn_days: 21 }
```

Note: in YAML flow style (`{ ... }`), put secret references in quotes: `password: "${FRITZ_PASSWORD}"`.

## Dashboard access

```yaml
dashboard:
  mode: vpn-domain              # vpn (default) | vpn-domain | public
  domain: homeguard.example.com
  listen_ip: 100.x.y.z          # VPN IP of the host
  tls:
    challenge: dns-01
    provider: cloudflare
    token: ${CLOUDFLARE_DNS_EDIT_TOKEN}
    wildcard: true              # *.example.com, keeps the subdomain out of CT logs
```

| Mode | Reachable via | Requirements |
|---|---|---|
| `vpn` | `https://<host>.<tailnet>.ts.net` | `tailscale serve` |
| `vpn-domain` | `https://homeguard.example.com`, VPN only | A record pointing to the VPN IP (DNS only), DNS API token for the certificate |
| `public` | internet, behind tunnel and access gate | tunnel + access policy + the dashboard's own login; actions still VPN-only |

The DNS token for the certificate needs write access to DNS (for one zone only). It belongs to the reverse proxy, not the hub, and is a deliberate exception next to ADR-1.

## Alert routing

```yaml
alerts:
  routing:
    CRITICAL: immediate
    HIGH: daily
    MEDIUM: weekly
    LOW: weekly
```

Each severity can be set to `immediate`, `daily`, `weekly` or `off`. Each channel can also have a minimum severity (e.g. push only for `CRITICAL`, email for everything).

## Public vs. private

| Repo | Visibility | Contents |
|---|---|---|
| `homeguard` | public | code, plugins, schema, example inventory, `compose.yaml`, agent script, reusable watchdog workflow |
| `homeguard-config` | **private** | your `inventory.yaml`, personal hardening checklist, canary list |
| `homeguard-watchdog` | **private** | workflow call with schedule and the repo variable `HOME_PUBLIC_IP` |

Secrets are in none of these repos, only in `.env` and `hub.env` on the host and as GitHub secrets in the watchdog repo.

**Getting the inventory onto the host:** copy it by hand, or clone the private config repo onto the host with a **read-only deploy key**.

## Setting up the watchdog

One file is enough in the private repo `homeguard-watchdog` (template: [examples/watchdog-caller.yml](examples/watchdog-caller.yml)):

```yaml
# .github/workflows/watchdog.yml
name: watchdog
on:
  schedule: [{ cron: "0 4 * * *" }]
  workflow_dispatch:
permissions: {}
jobs:
  watchdog:
    uses: <owner>/homeguard/.github/workflows/watchdog.yml@<version>
    with:
      target_ip: ${{ vars.HOME_PUBLIC_IP }}
      expected_open_ports: ""        # empty = no open port allowed
      domains: "example.com,example.org"
```

Always pin the version to a release tag or commit SHA, never to `main`. The workflow runs in the context of the calling private repo, so logs and results stay private.
