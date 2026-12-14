# Backlog

Format: Story mit Akzeptanzkriterien (AK). Reihenfolge innerhalb einer Phase ist die empfohlene Umsetzungsreihenfolge.

## Phase 0 – Härtung (manuell)

- **H-1** `HARDENING.md` Abschnitte 1–3 abarbeiten.
  AK: Alle Punkte abgehakt; externer Portscan (z. B. von einem Handy-Hotspot aus) zeigt keinen offenen Port am Heimanschluss.
- **H-2** Alarm-Account, healthchecks.io-Account und Canary-Tokens einrichten.
  AK: Testmail vom Alarm-Konto kommt im Haupt-Postfach an; jeder Köder einmal ausgelöst und Mail erhalten.

## Phase 1 – MVP

### E0 Repo-Hygiene (öffentliches Repo)
- **E0-1** Secret Scanning + Push Protection, Dependabot, CodeQL, Branch-Ruleset auf `main`, gitleaks-Pre-Commit-Hook, `SECURITY.md`.
  AK: Ein Test-Commit mit Fake-Token wird lokal von gitleaks und auf GitHub von Push Protection blockiert.
- **E0-2** Release-Pipeline: Multi-Arch-Image (`amd64`, `arm64`) nach GHCR, signiert, bei Tag `v*`.

### E1 Hub-Grundgerüst
- **E1-1** Quarkus-Projekt als Multi-Modul-Maven-Build: `core`, `plugins/*`, `app`.
  AK: `mvn verify` grün; `/q/health` antwortet.
- **E1-2** Inventar laden aus `config/inventory.yaml`, JSON-Schema `config/inventory.schema.json`, Validierung beim Start, Secrets nur über `${ENV}`-Referenzen.
  AK: Ungültiges Inventar → Start bricht mit klarer Fehlermeldung (Pfad + erwarteter Typ) ab; Klartext-Secret wird abgelehnt; Secrets erscheinen nie im Log.
- **E1-2b** Plugin-Aktivierung und Overrides (`plugins.enabled`, `checks`, Asset-Overrides, Platzhalter) gemäß CONFIGURATION.md.
  AK: Tests decken die Vorrang-Reihenfolge ab; deaktivierter Check wird nie geplant.
- **E1-3** Datenmodell und Flyway-Migrationen (siehe ARCHITECTURE.md).
  AK: Tests mit Testcontainers-PostgreSQL.
- **E1-4** Check-Engine: `Check`-Interface, Scheduler pro Check, Timeout (60 s), Fehler eines Checks stoppt keine anderen.
  AK: Ein absichtlich fehlerhafter Check erzeugt `CheckRun.outcome=ERROR`, die anderen laufen weiter.
- **E1-5** Baseline/Diff: Normalisierung, Hash, strukturierter JSON-Diff, Finding-Lebenszyklus.
  AK: Erster Lauf → Baseline, kein Finding. Änderung → genau ein Finding. Wiederholung → kein zweites Finding, `lastSeen` aktualisiert.

### E2 Alarmierung
- **E2-0** `AlertChannel`-Interface und Routing nach Severity (`immediate`, `daily`, `weekly`, `off`).
- **E2-1** Mail-Kanal über SMTP des Alarm-Kontos, Qute-Templates für Sofortalarm, Tagesdigest, Wochenreport.
  AK: CRITICAL innerhalb von 2 min nach Erkennung im Postfach; Betreff beginnt mit `[homeguard][CRITICAL]` für Mail-Filter.
- **E2-2** Tagesdigest 07:30 und Wochenreport Montag 08:00 (Europe/Bucharest); leerer Digest wird nicht verschickt.
  AK: Wochenreport enthält offene Findings je Bereich, `EXPECTED`-Änderungen, fehlgeschlagene Checks.
- **E2-3** Heartbeat an healthchecks.io alle 15 min.
  AK: Hub stoppen → nach spätestens 45 min Mail von healthchecks.io.

### E3 Website-Plugin
- **E3-1** `web.tls.expiry`, `web.tls.config`, `web.https-redirect`, `web.uptime`.
- **E3-2** `web.headers` mit Fix-Hinweis je Hosting-Typ (Cloudflare Transform Rule vs. `.htaccess` bei Shared Hosting).
- **E3-3** `web.content` und `web.script-sources` über HTTPS-Crawl der konfigurierten Pfade.
  AK: Manuell eingefügtes `<script src="https://evil.example">` auf einer Testseite → CRITICAL-Finding.
- **E3-4** `dns.records`, `dns.email-auth`, `dns.caa` mit Abfrage über zwei Resolver (1.1.1.1, 9.9.9.9).
- **E3-5** `ct.new-certs` über crt.sh, `domain.expiry`, `domain.lock`, `domain.nameservers` über RDAP.
- **E3-6** Deploy-Korrelation: `web.content`-Diff + erfolgreicher Deploy-Workflow im verknüpften Repo innerhalb 30 min → `EXPECTED`.
  AK: Normaler Deploy über GitHub Actions erzeugt keinen Alarm, nur einen Eintrag im Wochenreport.

### E4 Watchdog
- **E4-1** Watchdog, Workflow mit Cron, nmap Top-1000 TCP gegen `HOME_PUBLIC_IP`. Umsetzung als wiederverwendbarer Workflow (`workflow_call`) in diesem Repo, Aufruf aus einem privaten Repo.
  AK: Offener Testport → Workflow rot → GitHub-Mail.
- **E4-2** `net.fritz.public-ip` im Hub: öffentliche IP per TR-064 lesen, bei Änderung Repo-Variable setzen.
- **E4-3** Redundante Website-Checks (TLS-Ablauf, Content-Hash) im Watchdog.

## Phase 2 – Accounts, FRITZ!Box, NAS

### E5 Account-Plugin
- **E5-1** GitHub: `gh.ssh-keys`, `gh.deploy-keys`, `gh.webhooks`, `gh.collaborators`, `gh.actions-secrets`, `gh.rulesets`, `gh.repo-security`.
  AK: Neuer Deploy-Key in einem Test-Repo → CRITICAL innerhalb eines Laufs.
- **E5-2** gitleaks als Job im Watchdog über alle eigenen Repos.
- **E5-3** Cloudflare: `cf.dns`, `cf.settings`, `cf.audit` (Filter: Aktionen, die nicht von meinem Account stammen).
- **E5-4** Tailscale: `ts.devices`, `ts.key-expiry`, `ts.acl`, `ts.device-approval`.
- **E5-5** HIBP: `acc.hibp` für alle Adressen im Inventar, max. 1 Lauf pro Tag.
- **E5-6** Manuelle Quartals-Checklisten (`acc.manual-review`, `nas.manual-review`): erscheinen im Wochenreport, Bestätigung per Link im Dashboard.

### E6 FRITZ!Box-Plugin (TR-064)
- **E6-1** TR-064-Client (SOAP über HTTP Digest Auth) mit eigenem Benutzer.
- **E6-2** `net.fritz.firmware`, `net.fritz.port-forwards`, `net.fritz.ipv6-exposure`, `net.fritz.upnp`, `net.fritz.remote-access`.
- **E6-3** `net.fritz.hosts`: Host-Liste als Snapshot, bekannte Geräte im Inventar benennbar.
  AK: Neues Handy im WLAN → HIGH-Finding mit MAC und Hostname; „Gerät bekannt“ per Dashboard-Link.

### E7 NAS-Plugin
- **E7-1** Syslog-Empfänger (TCP 5514, nur `127.0.0.1`), Parser für DSM-Log-Formate.
- **E7-2** Regeln: `nas.login.foreign-ip`, `nas.login.failures`, `nas.user-created`, `nas.package-change`, `nas.backup.age`, `nas.snapshot.age`.
  AK: Fehlgeschlagene Logins provozieren → HIGH-Finding.
- **E7-3** `nas.exposure-lan`: nmap aus dem Hub gegen die LAN-IP des NAS, Soll-Ports aus dem Inventar.

## Phase 3 – PC, fremde Netze, Dashboard

### E8 Windows-Agent
- **E8-1** Endpoint `POST /api/agent/report` mit Geräte-Token (gehasht gespeichert).
- **E8-2** `agent/queries.yaml` und PowerShell-Agent; Installation per Skript inkl. Aufgabenplanung.
  AK: Report kommt über Tailscale an, auch aus einem Standort mit `trusted: false`.
- **E8-3** Checks `pc.*` laut CHECKS.md.
  AK: Testweise neuer lokaler Admin → CRITICAL.
- **E8-4** `net.untrusted.hosts` aus `arp_cache`, nur wenn der PC in einem Netz mit `trusted: false` ist (Erkennung über Gateway-MAC).

### E9 Dashboard und Score
- **E9-1** Übersicht: Score 0–100 je Bereich (gewichtete Posture-Ergebnisse), offene Findings, letzte Läufe.
- **E9-2** Finding-Aktionen: bestätigen, als erwartet markieren (Baseline übernehmen), schließen.
- **E9-3** Score-Verlauf im Wochenreport.
- **E9-4** Dashboard unter eigener Domain (ADR-9): Caddy im Compose-Projekt, `dashboard.mode: vpn-domain`, Wildcard-Zertifikat per DNS-01.
  AK: Domain öffnet das Dashboard nur mit aktivem VPN; ohne VPN keine Verbindung; Subdomain erscheint nicht in crt.sh.
- **E9-5** Optional `dashboard.mode: public` mit Tunnel und Zugangsschutz.
  AK: Ohne Login kein Zugriff; „Baseline übernehmen“ und andere Aktionen liefern außerhalb des VPN `403`.

## Phase 4 – Optional

- **E10-1** KI-Zusammenfassung des Wochenreports (Claude API), nur mit pseudonymisierten Daten (keine IPs, MACs, Hostnamen).
- **E10-2** osquery-TLS-Server im Hub statt PowerShell-Agent.
- **E10-3** Blog-Serie: Threat Model, Architektur, Lessons Learned.
- **E10-4** Öffentliches Release: README auf Englisch, Beispiel-Inventar, Plugin-Anleitung.
