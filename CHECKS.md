# Check-Katalog

Typ: **P** = Posture (Soll-Zustand), **D** = Detect (Änderung gegenüber Baseline).
Severity ist der Default; im Inventar pro Asset überschreibbar.

## Websites

Gilt für alle Einträge unter `websites` im Inventar.

| ID | Typ | Was | Quelle | Severity | Phase |
|---|---|---|---|---|---|
| `web.tls.expiry` | P | Zertifikat läuft in < 14 Tagen ab (WARN), < 3 Tagen (FAIL) | TLS-Handshake | HIGH | 1 |
| `web.tls.config` | P | Nur TLS 1.2+, gültige Kette, Hostname passt | TLS-Handshake | MEDIUM | 1 |
| `web.headers` | P | HSTS, CSP, X-Content-Type-Options, Referrer-Policy, Permissions-Policy, X-Frame-Options bzw. `frame-ancestors` | HTTP-Response | MEDIUM | 1 |
| `web.https-redirect` | P | HTTP leitet auf HTTPS um | HTTP | MEDIUM | 1 |
| `web.content` | D | Hash von HTML, JS, CSS der Seiten aus `paths` | HTTPS-Crawl | CRITICAL | 1 |
| `web.script-sources` | D | Liste aller eingebundenen Script- und iframe-Quellen; neue fremde Domain = Alarm | jsoup | CRITICAL | 1 |
| `web.uptime` | P | Erreichbar, Statuscode 200 | HTTP | HIGH | 1 |
| `dns.records` | D | A, AAAA, CNAME, MX, NS, TXT, CAA | dnsjava, mehrere Resolver | CRITICAL | 1 |
| `dns.email-auth` | P | SPF vorhanden, DMARC mit `p=quarantine` oder `reject`; ohne Mailversand: `v=spf1 -all` und DMARC `reject` | DNS | MEDIUM | 1 |
| `dns.caa` | P | CAA-Record begrenzt Zertifizierungsstellen | DNS | LOW | 1 |
| `ct.new-certs` | D | Neue Zertifikate für die Domain und Subdomains in Certificate-Transparency-Logs | crt.sh | HIGH | 1 |
| `domain.expiry` | P | Domain läuft in < 30 Tagen ab | RDAP | HIGH | 1 |
| `domain.lock` | P | Status `clientTransferProhibited` gesetzt | RDAP | HIGH | 1 |
| `domain.nameservers` | D | Nameserver geändert (Domain-Hijacking) | RDAP + DNS | CRITICAL | 1 |
| `web.deploy-correlation` | – | Kein eigener Check: ordnet `web.content`-Diffs erfolgreichen Deploy-Workflows zu | GitHub API | – | 1 |

## Externe Angriffsfläche (Watchdog)

| ID | Typ | Was | Quelle | Severity | Phase |
|---|---|---|---|---|---|
| `ext.home.ports` | P | Heimanschluss: nur `expected_open_ports` offen, Default 0 (Top 1000 TCP) | nmap im Watchdog | CRITICAL | 1 |
| `ext.web.redundant` | P | `web.tls.expiry` und `web.content` noch einmal von außen | Watchdog | HIGH | 1 |
| `ext.hub.heartbeat` | P | Hub meldet sich alle 15 min | healthchecks.io | CRITICAL | 1 |

## Accounts

| ID | Typ | Was | Quelle | Severity | Phase |
|---|---|---|---|---|---|
| `acc.hibp` | D | Neue Breaches für alle Mailadressen im Inventar | HIBP API v3 | HIGH | 2 |
| `gh.ssh-keys` | D | SSH- und Signing-Keys des Accounts | GitHub API | CRITICAL | 2 |
| `gh.deploy-keys` | D | Deploy-Keys pro Repo | GitHub API | CRITICAL | 2 |
| `gh.webhooks` | D | Webhooks pro Repo | GitHub API | CRITICAL | 2 |
| `gh.collaborators` | D | Collaborators pro Repo | GitHub API | CRITICAL | 2 |
| `gh.actions-secrets` | D | Namen der Actions-Secrets pro Repo | GitHub API | HIGH | 2 |
| `gh.rulesets` | P | `main` geschützt (Pull Request oder Pflicht-Status-Check) | GitHub API | MEDIUM | 2 |
| `gh.repo-security` | P | Secret Scanning, Push Protection und Dependabot aktiv | GitHub API | MEDIUM | 2 |
| `gh.gitleaks` | P | Kein Secret in der Git-Historie | gitleaks im Watchdog | HIGH | 2 |
| `cf.dns` | D | DNS-Records in Cloudflare (ergänzt `dns.records` um nicht öffentliche Details) | Cloudflare API | CRITICAL | 2 |
| `cf.settings` | P | SSL-Modus „Full (strict)“, „Always Use HTTPS“, HSTS, Transform Rule für Header vorhanden | Cloudflare API | MEDIUM | 2 |
| `cf.audit` | D | Neue Audit-Log-Einträge, die nicht von mir stammen | Cloudflare API | CRITICAL | 2 |
| `ts.devices` | D | Geräte im Tailnet | Tailscale API | CRITICAL | 2 |
| `ts.key-expiry` | P | Node-Keys laufen in < 14 Tagen ab; Key-Expiry nicht deaktiviert außer beim NAS | Tailscale API | MEDIUM | 2 |
| `ts.acl` | D | ACL-Policy geändert | Tailscale API | HIGH | 2 |
| `ts.device-approval` | P | Device Approval aktiv | Tailscale API | HIGH | 2 |
| `acc.manual-review` | P | Quartals-Bestätigung: 2FA/Passkey aktiv bei allen Accounts aus `manual_review.items`; Recovery-Codes offline | Checkliste im Wochenreport | MEDIUM | 2 |

## Netzwerk

| ID | Typ | Was | Quelle | Severity | Phase |
|---|---|---|---|---|---|
| `net.fritz.firmware` | P | FRITZ!OS aktuell (Vergleich mit installierter und verfügbarer Version) | TR-064 | MEDIUM | 2 |
| `net.fritz.port-forwards` | P | Keine IPv4-Portfreigaben | TR-064 | CRITICAL | 2 |
| `net.fritz.ipv6-exposure` | P | Keine IPv6-Freigaben bzw. „Exposed Host“ | TR-064 | CRITICAL | 2 |
| `net.fritz.upnp` | P | UPnP-Portfreigaben durch Geräte deaktiviert | TR-064 | HIGH | 2 |
| `net.fritz.remote-access` | P | Fernzugriff auf die FRITZ!Box aus dem Internet aus (MyFRITZ!-Freigaben) | TR-064 | HIGH | 2 |
| `net.fritz.hosts` | D | Geräte im LAN des Standorts (MAC, Name); unbekanntes Gerät = Alarm | TR-064 Host-Liste | HIGH | 2 |
| `net.fritz.public-ip` | – | Liest die öffentliche IP und setzt `HOME_PUBLIC_IP` im privaten Watchdog-Repo | TR-064 | – | 1 |
| `net.untrusted.hosts` | D | Geräte in LANs mit `trusted: false` aus dem ARP-Cache des PCs | PC-Agent (`arp_cache`) | MEDIUM | 3 |
| `net.dns-filter` | P | DNS-Filter aktiv (falls eingerichtet) | Testauflösung einer Block-Domain | LOW | 3 |

## NAS (ohne Admin-Credentials, siehe ADR-2)

| ID | Typ | Was | Quelle | Severity | Phase |
|---|---|---|---|---|---|
| `nas.login.foreign-ip` | D | Erfolgreicher Login von IP außerhalb LAN `192.168.178.0/24` und Tailnet `100.64.0.0/10` | Syslog | CRITICAL | 2 |
| `nas.login.failures` | D | > 5 fehlgeschlagene Logins in 10 min | Syslog | HIGH | 2 |
| `nas.user-created` | D | Neuer Benutzer oder Gruppenwechsel nach `administrators` | Syslog | CRITICAL | 2 |
| `nas.package-change` | D | Paket installiert oder entfernt | Syslog | HIGH | 2 |
| `nas.backup.age` | P | Letzter erfolgreicher Hyper Backup < 26 h | Syslog | HIGH | 2 |
| `nas.snapshot.age` | P | Letzter Snapshot < 26 h | Syslog | HIGH | 2 |
| `nas.exposure-lan` | P | Nur erwartete Dienste offen (z. B. DSM HTTPS 5001, SMB 445); kein SSH 22, kein Telnet 23, kein HTTP 5000, kein FTP 21 | nmap aus dem Hub gegen LAN-IP | HIGH | 2 |
| `nas.manual-review` | P | Quartals-Bestätigung: `admin` deaktiviert, 2FA erzwungen, Auto-Block an, Firewall-Regeln, QuickConnect aus, Auto-Update an, Security Advisor ohne Befund | Checkliste im Wochenreport | MEDIUM | 2 |

Hinweis: LAN-Subnetz `192.168.178.0/24` ist der FRITZ!Box-Standard; im Inventar anpassen.

## Windows-PC (osquery)

| ID | Typ | Was | osquery-Tabelle | Severity | Phase |
|---|---|---|---|---|---|
| `pc.bitlocker` | P | Systemlaufwerk verschlüsselt, Schutz aktiv | `bitlocker_info` | HIGH | 3 |
| `pc.defender` | P | Antivirus und Firewall laut Sicherheitscenter aktiv | `windows_security_center` | HIGH | 3 |
| `pc.admins` | D | Mitglieder der lokalen Administratoren-Gruppe | `user_groups`, `groups`, `users` | CRITICAL | 3 |
| `pc.daily-user-not-admin` | P | Alltags-Account ist kein Admin | `user_groups` | MEDIUM | 3 |
| `pc.autostart` | D | Autostart-Einträge | `startup_items` | HIGH | 3 |
| `pc.services` | D | Dienste mit Starttyp „Automatisch“ | `services` | HIGH | 3 |
| `pc.scheduled-tasks` | D | Geplante Aufgaben (ohne Microsoft-Standardpfade) | `scheduled_tasks` | HIGH | 3 |
| `pc.listening-ports` | D | Prozesse mit offenen Ports | `listening_ports` + `processes` | MEDIUM | 3 |
| `pc.programs` | D | Installierte Programme | `programs` | LOW | 3 |
| `pc.browser-extensions` | D | Chrome- und Edge-Erweiterungen | `chrome_extensions` | HIGH | 3 |
| `pc.os-patch` | P | Letztes Windows-Update < 35 Tage | `patches` | MEDIUM | 3 |
| `pc.tailscale` | P | Tailscale-Dienst läuft | `services` | MEDIUM | 3 |
| `pc.agent-freshness` | P | Letzter Report < 7 Tage | Hub | LOW | 3 |
