# Konfiguration

Alles, was ein konkretes Setup ausmacht, steht in **einer** Datei: `config/inventory.yaml`. Der Code enthält keine Annahmen über deine Geräte, Domains oder Accounts.

## Grundprinzipien

- **Ein Inventar, validiert per Schema.** `config/inventory.schema.json` beschreibt jedes Feld. Beim Start prüft der Hub das Inventar und bricht bei Fehlern mit verständlicher Meldung ab. Mit der Zeile `# yaml-language-server: $schema=./inventory.schema.json` bekommst du Autovervollständigung in VS Code oder IntelliJ.
- **Secrets nur als Referenz.** Werte wie `${SMTP_PASSWORD}` werden zur Laufzeit aus Umgebungsvariablen bzw. Docker-Secrets gelesen. Klartext-Secrets im Inventar lehnt der Validator ab.
- **Alles schaltbar.** Plugins, einzelne Checks, Severity, Zeitpläne und Alarm-Routing lassen sich überschreiben.

## Aufbau

| Abschnitt | Zweck |
|---|---|
| `version` | Schema-Version, aktuell `1` |
| `owner` | Zeitzone für Zeitpläne und Reports |
| `alerts` | Kanäle, Routing nach Severity, Digest-Zeiten, Heartbeat |
| `plugins` | Welche Plugins aktiv sind |
| `checks` | Globale Overrides pro Check-ID (auch mit Platzhalter, z. B. `web.*`) |
| `sites` | Standorte mit LAN, Vertrauenslevel und Router |
| `vpn` | Overlay-VPN (z. B. Tailscale) inkl. erwarteter Geräte |
| `nas`, `pcs`, `websites` | Assets; jedes Asset kann eigene `checks`-Overrides haben |
| `accounts` | Online-Accounts, API-Tokens, Mailadressen für Leak-Prüfung, manuelle Checklisten |
| `canaries` | Nur Anzahl und Datum des letzten Tests, keine Namen oder Orte |
| `dashboard` | Erreichbarkeit des Dashboards: VPN-Name, eigene Domain oder öffentlich (Opt-in) |

Ein vollständiges Beispiel steht in [config/inventory.example.yaml](config/inventory.example.yaml).

## Overrides und Vorrang

Vorrang von hoch nach niedrig:

1. Override am Asset (`websites[].checks`)
2. Globaler Override mit exakter ID (`checks."web.headers"`)
3. Globaler Override mit Platzhalter (`checks."web.*"`)
4. Default des Plugins

Mögliche Felder je Override: `enabled`, `severity`, `schedule`, plus check-spezifische Parameter (z. B. `warn_days` bei `web.tls.expiry`).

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

Hinweis: In YAML-Flow-Schreibweise (`{ ... }`) Secret-Referenzen in Anführungszeichen setzen: `password: "${FRITZ_PASSWORD}"`.

## Dashboard-Erreichbarkeit

```yaml
dashboard:
  mode: vpn-domain              # vpn (Default) | vpn-domain | public
  domain: homeguard.example.com
  listen_ip: 100.x.y.z          # VPN-IP des Hosts
  tls:
    challenge: dns-01
    provider: cloudflare
    token: ${CLOUDFLARE_DNS_EDIT_TOKEN}
    wildcard: true              # *.example.com, Subdomain taucht nicht in CT-Logs auf
```

| Modus | Erreichbar über | Voraussetzung |
|---|---|---|
| `vpn` | `https://<host>.<tailnet>.ts.net` | `tailscale serve` |
| `vpn-domain` | `https://homeguard.example.com`, nur im VPN | A-Record auf die VPN-IP (DNS-only), DNS-API-Token für das Zertifikat |
| `public` | Internet, hinter Tunnel und Zugangsschutz | Tunnel + Access-Policy + eigener Dashboard-Login; Aktionen trotzdem nur im VPN |

Der DNS-Token für das Zertifikat braucht Schreibrechte auf DNS (nur für die eine Zone). Er gehört zum Reverse-Proxy, nicht zum Hub, und ist damit eine bewusste Ausnahme neben ADR-1.

## Alarm-Routing

```yaml
alerts:
  routing:
    CRITICAL: immediate
    HIGH: daily
    MEDIUM: weekly
    LOW: weekly
```

Jede Severity kann auf `immediate`, `daily`, `weekly` oder `off` gestellt werden. Jeder Kanal kann zusätzlich eine Mindest-Severity haben (z. B. Push nur für `CRITICAL`, Mail für alles).

## Öffentlich vs. privat

| Repo | Sichtbarkeit | Inhalt |
|---|---|---|
| `homeguard` | öffentlich | Code, Plugins, Schema, Beispiel-Inventar, `compose.yaml`, Agent-Skript, wiederverwendbarer Watchdog-Workflow |
| `homeguard-config` | **privat** | deine `inventory.yaml`, persönliche Härtungs-Checkliste, Köder-Liste |
| `homeguard-watchdog` | **privat** | Workflow-Aufruf mit Cron und Repo-Variable `HOME_PUBLIC_IP` |

Secrets liegen in keinem Repo, nur in der `.env` auf dem Host und als GitHub-Secrets im Watchdog-Repo.

**Das Inventar auf den Host bringen:** entweder manuell kopieren oder das private Config-Repo mit einem **read-only Deploy-Key** auf den Host klonen.

## Watchdog einrichten

Im privaten Repo `homeguard-watchdog` genügt eine Datei:

```yaml
# .github/workflows/watchdog.yml
name: watchdog
on:
  schedule: [{ cron: "0 5 * * *" }]
  workflow_dispatch:
jobs:
  scan:
    uses: <owner>/homeguard/.github/workflows/watchdog.yml@<version>
    with:
      target_ip: ${{ vars.HOME_PUBLIC_IP }}
      expected_open_ports: ""        # leer = kein offener Port erlaubt
      domains: "example.com,example.org"
```

Die Version immer auf einen Release-Tag oder Commit-Hash pinnen, nie auf `main`. Der Workflow läuft im Kontext des aufrufenden privaten Repos, Logs und Ergebnisse bleiben damit privat.
