# homeguard

Self-hosted Security-Hub für private Setups mit mehreren Standorten.
homeguard prüft zwei Dinge über alle Bereiche hinweg:

- **Posture:** Ist alles so gehärtet, wie es sein soll? Jeder Check liefert `PASS` / `WARN` / `FAIL` plus konkrete Fix-Anleitung.
- **Detect:** Hat sich etwas verändert, das nicht von dir kommt? Snapshot → Vergleich mit akzeptierter Baseline → Finding → Alarm.

> Status: Spezifikation, Implementierung folgt. Doku vorerst auf Deutsch, englische Fassung ist geplant.

## Ziele

1. **Ein Ort für alles:** NAS, Netzwerk, PCs, Websites und Online-Accounts in einem Report.
2. **Alarm nur bei Relevanz:** Kritisches sofort, alles andere gebündelt im Tagesdigest bzw. Wochenreport.
3. **Read-only by design:** homeguard ändert nichts an Zielsystemen. Wer den Hub kompromittiert, erbeutet nur Lese-Tokens.
4. **Überlebt die Kompromittierung des Hosts:** Ein externer Watchdog und ein Heartbeat erkennen, wenn der Hub ausfällt oder manipuliert wird.
5. **Konfigurierbar statt hart verdrahtet:** Das eigene Setup steckt komplett in einer privaten `inventory.yaml`. Plugins und Checks lassen sich einzeln aktivieren, Severity und Zeitplan überschreiben.

## Nicht-Ziele

- Kein EDR, IDS oder Virenscanner. homeguard prüft, ob die vorhandenen Schutzmechanismen aktiv sind.
- Kein automatisches Beheben. Fixes macht immer ein Mensch, mit der Anleitung aus dem Finding.
- Kein Ersatz für Backups.

## Unterstützte Assets

| Bereich | Plugin | Quelle |
|---|---|---|
| NAS | Synology DSM | Syslog, LAN-Exposure-Scan, Checklisten (ohne Admin-Zugangsdaten) |
| Netzwerk | FRITZ!Box, nicht verwaltete Router | TR-064-API bzw. ARP-Daten vom PC-Agent |
| VPN / Overlay | Tailscale | Tailscale API |
| PCs | Windows (weitere über osquery möglich) | osquery-Agent |
| Websites | beliebige HTTPS-Sites, statisch oder GitHub Pages, optional hinter Cloudflare | HTTPS, DNS, RDAP, Certificate-Transparency-Logs |
| Accounts | GitHub, Cloudflare, Have I Been Pwned, manuelle Checklisten für alles ohne API | jeweilige APIs |

## Komponenten

| Komponente | Läuft auf | Aufgabe |
|---|---|---|
| **Hub** | NAS oder Homeserver (Container) | Scheduler, Checks, Baseline/Diff, Findings, Alarme, Dashboard (nur im VPN) |
| **Watchdog** | GitHub Actions in einem **privaten** Repo | Blick von außen: Portscan des Heimanschlusses, Website-Checks, unabhängig vom Hub |
| **PC-Agent** | Windows (Aufgabenplanung) | osquery-Abfragen → Report an den Hub über das VPN |
| **Heartbeat** | healthchecks.io o. ä. | Alarm, wenn der Hub sich nicht mehr meldet |
| **Köder** | NAS, PC, Repos | Canary-Tokens, die direkt alarmieren, ganz ohne Hub |

Details: [ARCHITECTURE.md](ARCHITECTURE.md)

## Alarmierung

| Severity | Zustellung | Beispiele |
|---|---|---|
| `CRITICAL` | sofort | offener Port am Heimanschluss, neues VPN-Gerät, neuer NAS-Admin, Website-Inhalt ohne Deploy geändert |
| `HIGH` | Tagesdigest | neues Zertifikat in CT-Logs, unbekanntes Gerät im LAN, Treffer in einem Datenleck, Festplattenverschlüsselung aus |
| `MEDIUM` / `LOW` | Wochenreport | fehlende Security-Header, Firmware-Update verfügbar, Token läuft bald ab |

Kanäle sind Plugins: zuerst Mail (SMTP), später z. B. Telegram oder ntfy.

## Dokumente

| Datei | Inhalt |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | Komponenten, Datenmodell, Plugin-Interface, Entscheidungen (ADRs), Absicherung des Hubs selbst |
| [CONFIGURATION.md](CONFIGURATION.md) | Aufbau der `inventory.yaml`, Overrides, Secrets, öffentliche vs. private Repos |
| [CHECKS.md](CHECKS.md) | Katalog aller Checks mit ID, Typ, Quelle, Severity, Phase |
| [HARDENING.md](HARDENING.md) | Generische Härtungs-Checkliste, die vor dem Monitoring steht |
| [BACKLOG.md](BACKLOG.md) | Epics und Stories mit Akzeptanzkriterien |
| [SECURITY.md](SECURITY.md) | Schwachstellen melden |
| [config/inventory.example.yaml](config/inventory.example.yaml) | Beispiel-Inventar |

## Stand

| Bereich | Status |
|---|---|
| Spezifikation (Architektur, Checks, Konfiguration, Backlog) | fertig |
| Inventar-Schema + Validator (`config/inventory.schema.json`, `tools/validate_inventory.py`) | fertig, in CI |
| Watchdog als wiederverwendbarer Workflow (Portscan, TLS, HTTPS) | fertig, Content-Hash folgt |
| Repo-Absicherung: CI, CodeQL, Dependabot, gitleaks | fertig; GitHub-Einstellungen manuell (siehe unten) |
| Deployment-Vorlagen (`deploy/`) inkl. Caddy für eigene Domain | Entwurf, noch nicht auf einem NAS getestet |
| Windows-Agent (`agent/`) | Entwurf, noch nicht auf Windows getestet |
| Hub (Quarkus) | offen, nächster Schritt: Backlog E1 |

**Einmalig in den Repo-Einstellungen aktivieren:** Secret Scanning + Push Protection, Dependabot Alerts, Private Vulnerability Reporting, Branch-Ruleset für `main`. Lokal: `pip install pre-commit && pre-commit install`.

## Repo-Struktur

```
.github/workflows/   ci.yml, codeql.yml, watchdog.yml (wiederverwendbar)
agent/               Windows-Agent: install.ps1, homeguard-agent.ps1, queries.json
config/              inventory.schema.json, inventory.example.yaml
deploy/              compose.yaml, Caddyfile, Dockerfile.caddy, .env.example
examples/            watchdog-caller.yml für dein privates Watchdog-Repo
tools/               validate_inventory.py
```

## Wichtig: Was nicht in dieses Repo gehört

Deine `inventory.yaml`, Secrets, Namen und Orte deiner Köder sowie Watchdog-Läufe gegen deine eigene IP gehören in **private** Repos. Actions-Logs öffentlicher Repos sind öffentlich. Siehe [CONFIGURATION.md](CONFIGURATION.md#öffentlich-vs-privat).

## Lizenz

Apache License 2.0
