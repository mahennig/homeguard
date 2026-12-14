# Architektur

## Überblick

```mermaid
flowchart LR
  subgraph HOME["Standort A – vertrauenswürdig"]
    NAS["NAS<br/>Container-Host"]
    HUB["homeguard Hub<br/>Quarkus + PostgreSQL"]
    FB["Router<br/>z. B. FRITZ!Box"]
    NAS --- HUB
  end

  subgraph AWAY["Standort B – nicht vertrauenswürdig"]
    PC["PC<br/>osquery + Agent"]
  end

  subgraph EXT["Extern"]
    WD["Watchdog<br/>GitHub Actions (privat)"]
    HC["Heartbeat-Dienst"]
    CT["Canary-Tokens"]
    APIs["GitHub · Cloudflare · Tailscale<br/>HIBP · crt.sh · RDAP · DNS"]
    WEB["Websites"]
    MAIL["Haupt-Postfach"]
  end

  PC -- "Report über VPN" --> HUB
  HUB -- "TR-064" --> FB
  NAS -- "Syslog" --> HUB
  HUB -- "read-only Tokens" --> APIs
  HUB -- "HTTPS" --> WEB
  HUB -- "Heartbeat alle 15 min" --> HC
  HUB -- "SMTP (Alarm-Konto)" --> MAIL
  WD -- "Portscan Heim-IP, Website-Checks" --> HOME
  WD -- "Workflow-Fehler → Mail" --> MAIL
  HC -- "Heartbeat fehlt → Mail" --> MAIL
  CT -- "Köder ausgelöst → Mail" --> MAIL
```

Drei Wege führen ins Postfach, und zwei davon (Heartbeat, Canary) funktionieren auch dann, wenn der Host des Hubs kompromittiert oder offline ist. Der Watchdog prüft von außen, was der Hub von innen nicht sehen kann.

## Komponenten

### 1. Hub

- **Stack:** Java 21, Quarkus (REST, REST Client, Scheduler, Hibernate ORM Panache, Flyway, Mailer, Qute, SmallRye Health), PostgreSQL.
- **Bibliotheken:** dnsjava (DNS), jsoup (HTML/Script-Quellen), nmap-Binary im Image für Scans im LAN.
- **Image:** Multi-Arch (`amd64`, `arm64`), veröffentlicht auf GHCR mit versionierten Releases.
- **RAM-Budget:** max. 512 MB für den Hub. Bei Engpass: Quarkus Native Image.
- **UI:** Qute-Dashboard, gebunden an `127.0.0.1`, nach außen nur über das VPN. Kein Port am Router.
  - Standard: `tailscale serve` unter `<nas>.<tailnet>.ts.net`.
  - Optional eigene Domain (ADR-9): Reverse-Proxy (Caddy) im Compose-Projekt, lauscht nur auf der VPN-IP, Zertifikat per DNS-01 über die DNS-API, z. B. `homeguard.example.com` → A-Record auf `100.x.y.z`, DNS-only.
  - Optional öffentlich (Opt-in): Tunnel nach außen (z. B. Cloudflare Tunnel) plus Zugangsschutz (z. B. Cloudflare Access mit Passkey), zusätzlich eigener Dashboard-Login. Schreibende Aktionen im Dashboard sind dann nur über die VPN-IP möglich.

### 2. Watchdog (GitHub Actions)

- Dieses Repo stellt einen **wiederverwendbaren Workflow** bereit (`.github/workflows/watchdog.yml`, `on: workflow_call`).
- Jeder Nutzer ruft ihn aus einem **eigenen privaten Repo** per Cron auf. Grund: Actions-Logs öffentlicher Repos sind öffentlich und würden IP und Scan-Ergebnisse preisgeben.
- **Portscan Heimanschluss:** nmap Top-1000 TCP gegen die aktuelle öffentliche IPv4. Empfohlener Soll-Zustand: **kein offener Port** (ein Overlay-VPN wie Tailscale braucht keine Portfreigabe). Abweichung → Workflow schlägt fehl → GitHub mailt.
- **Öffentliche IP:** Der Hub liest sie vom Router und schreibt sie in die Repo-Variable `HOME_PUBLIC_IP` des privaten Watchdog-Repos. Einziger schreibender Token im System (ADR-1).
- **IPv6:** GitHub-Runner scannen kein IPv6 zuverlässig. IPv6-Freigaben prüft deshalb der Hub direkt am Router (`net.fritz.ipv6-exposure`).
- **Redundante Website-Checks:** TLS-Ablauf und Content-Hash, unabhängig vom Hub.
- **Optional:** Über die Tailscale-GitHub-Action mit ephemeral Key ins VPN, Ergebnisse an den Hub melden und `/q/health` prüfen.

### 3. PC-Agent

- osquery installiert, Agent ist ein PowerShell-Skript in der Windows-Aufgabenplanung, alle 6 Stunden und bei Anmeldung.
- Führt die Abfragen aus `agent/queries.json` mit `osqueryi --json` aus und sendet sie per HTTPS über das VPN an `/api/agent/report`. Installation: `agent/install.ps1`.
- Authentifizierung: zufälliges Geräte-Token pro Rechner, per DPAPI (LocalMachine) verschlüsselt in `%ProgramData%\homeguard`, Ordner nur für SYSTEM und Administratoren lesbar; der Hub kennt nur den SHA-256-Hash.
- PC offline (Reise): kein Alarm, solange der letzte Report jünger als die konfigurierte Frist ist (Default 7 Tage).
- Später: osquerys eingebauter TLS-Logger, der Hub implementiert dann Enroll-, Config- und Log-Endpunkte.

### 4. Heartbeat

Der Hub pingt alle 15 Minuten einen externen Heartbeat-Dienst (z. B. healthchecks.io). Bleibt der Ping aus, alarmiert der Dienst. So fällt ein stillgelegter oder manipulierter Hub auf.

### 5. Köder (Canary-Tokens)

Empfohlen sind Canary-Tokens (z. B. von canarytokens.org), die **direkt** an dein Postfach alarmieren, ohne den Hub:

| Köder-Typ | Typischer Ort | Löst aus bei |
|---|---|---|
| Office-Dokument | NAS-Freigabe, Dokumente-Ordner | Öffnen der Datei |
| Cloud-Zugangsschlüssel | privates Repo, Backup-Ordner | Nutzung des Schlüssels |
| DNS-Token in Textdatei | Entwickler-Ordner | Auflösen des Hostnamens |

**Namen und Orte deiner Köder gehören nie in ein öffentliches Repo.** Im Inventar steht nur, wie viele Köder existieren und wann sie zuletzt getestet wurden.

## Datenmodell

```
Asset          id, area, type, name, attributes(jsonb)
CheckRun       id, checkId, assetId, startedAt, durationMs, outcome(OK|ERROR), error
PostureResult  id, checkRunId, status(PASS|WARN|FAIL|UNKNOWN), message, fixHint
Snapshot       id, checkRunId, contentHash, content(jsonb)
Baseline       id, checkId, assetId, snapshotId, acceptedAt, acceptedBy(USER|CORRELATION)
Finding        id, checkId, assetId, severity, title, details(jsonb), fixHint,
               status(OPEN|ACKNOWLEDGED|EXPECTED|RESOLVED), firstSeen, lastSeen, notifiedAt
AgentDevice    id, name, tokenHash, lastReportAt
```

## Plugin-Interface

```java
public interface Check {
    String id();                 // z. B. "web.tls.expiry"
    Area area();                 // NAS, NETWORK, PC, WEBSITE, ACCOUNT
    Kind kind();                 // POSTURE oder DETECT
    String defaultSchedule();    // Cron-Ausdruck, im Inventar überschreibbar
    Severity defaultSeverity();  // im Inventar überschreibbar
    boolean appliesTo(Asset asset);
    CheckOutcome run(Asset asset, CheckContext ctx);
}

public interface AlertChannel {
    String type();               // "mail", später "telegram", "ntfy"
    void send(Alert alert);
}

// POSTURE → CheckOutcome.posture(status, message, fixHint)
// DETECT  → CheckOutcome.snapshot(normalizedJson)
```

- Ein Plugin ist ein Maven-Modul mit `@ApplicationScoped`-Beans, die `Check` oder `AlertChannel` implementieren.
- Plugins und einzelne Checks werden über das Inventar aktiviert (siehe [CONFIGURATION.md](CONFIGURATION.md)).
- `CheckContext` liefert HTTP-Client, die im Inventar referenzierten Secrets, Clock und Logger.
- Snapshots werden **normalisiert** (sortiert, volatile Felder entfernt), damit der Diff nur echte Änderungen zeigt.

## Baseline, Diff und Change-Korrelation

1. Erster Lauf eines DETECT-Checks: Snapshot wird Baseline, kein Finding.
2. Folgeläufe: Hash gleich → nichts. Hash anders → strukturierter JSON-Diff → Finding.
3. **Korrelation vor dem Alarm**, damit eigene Änderungen nicht nerven:
   - Website-Inhalt geändert und im verknüpften Repo lief kurz vorher ein Deploy-Workflow erfolgreich → `EXPECTED`, Baseline wird automatisch übernommen.
   - DNS geändert und das Cloudflare-Audit-Log zeigt eine Änderung durch den eigenen Account → `EXPECTED`.
   - Ohne Korrelationsquelle (z. B. manueller FTP-Upload) → Finding mit Link „Erwartet, Baseline übernehmen“, der nur im VPN funktioniert.
4. Ein offenes Finding wird nicht erneut gemeldet; bei Wiederholung zählt nur `lastSeen` hoch.

## Architektur-Entscheidungen (ADRs)

| # | Entscheidung | Begründung |
|---|---|---|
| ADR-1 | **Read-only gegenüber allen Zielsystemen.** Einzige Ausnahme: der Token, der `HOME_PUBLIC_IP` im privaten Watchdog-Repo setzt (nur „Variables: write“ auf genau dieses Repo). | Ein kompromittierter Hub darf nichts verändern können. |
| ADR-2 | **Keine NAS-Admin-Zugangsdaten im Hub.** NAS-Posture kommt aus Syslog, LAN-Exposure-Scan und einer Quartals-Checkliste. | DSM kennt keinen echten Read-only-Admin; Admin-Credentials auf dem überwachten System wären der Generalschlüssel. |
| ADR-3 | **Externer Watchdog außerhalb des Hosts.** | Der Hub kann sich nicht von außen sehen und kann bei Kompromittierung lügen. |
| ADR-4 | **Website-Integrität über öffentliches HTTPS, nicht über Hoster-Zugänge.** | Keine FTP-/Hoster-Zugangsdaten im Hub. Geprüft wird, was Besucher wirklich bekommen. |
| ADR-5 | **Eigenes Absender-Konto für Alarme.** | Das Haupt-Postfach ist der wertvollste Account; seine Zugangsdaten liegen nie auf dem Hub. |
| ADR-6 | **Kein Auto-Fix.** | Fixes mit Schreibrechten widersprechen ADR-1; Fehlalarme dürfen nie etwas kaputt machen. |
| ADR-7 | **Code öffentlich, Konfiguration privat.** Öffentliches `homeguard`, privates Config-Repo, privates Watchdog-Repo. | Das Projekt ist teilbar, ohne das eigene Netz offenzulegen. |
| ADR-8 | **Standorte haben ein Vertrauenslevel.** LANs mit `trusted: false` gelten als feindlich. | Fremde oder Provider-Router ohne Kontrolle; Geräte verlassen sich dort nur auf VPN und Host-Firewall. |
| ADR-9 | **Eigene Domain fürs Dashboard nur VPN-intern.** DNS-Record auf die VPN-IP (z. B. Tailscale `100.x`), Zertifikat per DNS-01-Challenge als **Wildcard**. Öffentlicher Zugriff (Tunnel + Zugangsschutz) nur als Opt-in, Aktionen bleiben VPN-only. | Das Dashboard listet alle Schwachstellen und ist das wertvollste Ziel. Wildcard verhindert, dass der Subdomain-Name in CT-Logs auftaucht. |

## Absicherung des Hubs selbst

| Risiko | Maßnahme |
|---|---|
| Container-Ausbruch | Nicht-Root-User, `read_only: true`, `cap_drop: [ALL]` (nmap läuft als TCP-Connect-Scan `-sT`, braucht keine Raw-Sockets), `no-new-privileges`, **kein** Docker-Socket |
| Token-Diebstahl | Alle Tokens read-only, mit Ablaufdatum, nur als Docker-Secrets bzw. `.env` mit Rechten `600` |
| Zugriff aufs Dashboard | Nur über VPN, zusätzlich VPN-ACL: nur eigene Geräte |
| Manipulierte Ergebnisse | Watchdog und Heartbeat sind unabhängig; Canary-Alarme laufen am Hub vorbei |
| Datenverlust | Datenbank-Volume im regelmäßigen Backup |
| Supply Chain | Dependabot, CodeQL, signierte Releases, Image-Digest in `compose.yaml` pinnen |

### Token-Übersicht (Least Privilege)

| Dienst | Token | Rechte |
|---|---|---|
| GitHub | Fine-grained PAT | Read-only: Administration, Metadata, Actions, Secrets (nur Namen) auf die eigenen Repos |
| GitHub (Watchdog) | Fine-grained PAT | Variables: write, nur das private Watchdog-Repo |
| Cloudflare | API-Token | Zone: Read, DNS: Read, Audit Logs: Read, nur eigene Zonen |
| Tailscale | OAuth-Client | `devices:read`, `policy_file:read` |
| HIBP | API-Key | kostenpflichtiges Abo |
| FRITZ!Box | Eigener Benutzer | nur für TR-064, kein Zugang aus dem Internet |
| SMTP | App-Passwort | Alarm-Konto, nur Versand |

## Deployment (Beispiel Synology)

```
/volume1/docker/homeguard/
├── compose.yaml        # hub + postgres, Image aus GHCR
├── .env                # Secrets, Rechte 600
├── config/inventory.yaml   # aus dem privaten Config-Repo
└── data/postgres/
```

- Container-Manager-Projekt aus `compose.yaml`.
- Eigener DSM-User `homeguard` ohne Admin-Rechte, nur Zugriff auf diesen Ordner.
- Log Center → Log-Versand an `127.0.0.1:5514/TCP` (Syslog-Empfänger im Hub).
- Dashboard nur im Tailnet veröffentlichen:
  - Standard: `tailscale serve --bg http://127.0.0.1:8080` → `https://<nas>.<tailnet>.ts.net`
  - Eigene Domain (ADR-9): `docker compose --profile vpn-domain up -d`, dann `tailscale serve --bg --tcp 443 tcp://127.0.0.1:8443`; Caddy terminiert TLS mit dem Wildcard-Zertifikat. Syntax je nach Tailscale-Version prüfen.
- Vorlagen: `deploy/compose.yaml`, `deploy/Caddyfile`, `deploy/Dockerfile.caddy`, `deploy/.env.example`.
