# Härtung – generische Checkliste

Erst härten, dann überwachen. Die Reihenfolge entspricht dem typischen Risiko. Hinter vielen Punkten steht die Check-ID, die ihn später automatisch prüft.

Tipp: Kopiere diese Liste in dein privates Config-Repo und ergänze sie um deine konkreten Systeme.

## 1. Accounts (größtes Risiko)

- [ ] Passwortmanager, jedes Passwort einzigartig.
- [ ] **Haupt-Mailkonto:** Passkey oder Hardware-Key, Recovery-Daten aktuell, unbekannte Sitzungen und Drittanbieter-Apps entfernen.
- [ ] **Domain-Registrar:** 2FA und Transfer-Lock. Wer den Registrar hat, hat die Domain. → `domain.lock`
- [ ] **DNS-/CDN-Anbieter (z. B. Cloudflare):** 2FA, ungenutzte API-Tokens löschen. → `cf.audit`
- [ ] **GitHub:** Passkey, alte SSH-Keys und Tokens löschen, Fine-grained Tokens mit Ablaufdatum. → `gh.ssh-keys`
- [ ] **Webhoster:** 2FA, nur FTPS/SFTP, Zugangsdaten nur als CI-Secret.
- [ ] **VPN (z. B. Tailscale):** Device Approval an, Key-Expiry nur für Server deaktivieren. → `ts.device-approval`
- [ ] Recovery-Codes aller Accounts offline gelagert.
- [ ] **Eigenes Alarm-Konto** für homeguard anlegen (2FA, App-Passwort nur für SMTP). → ADR-5

## 2. NAS (Beispiel Synology)

- [ ] Kein Relay-Dienst (QuickConnect o. ä.), keine Portfreigabe am Router, Fernzugriff nur über VPN. → `ext.home.ports`, `net.fritz.port-forwards`
- [ ] Standard-`admin` deaktiviert; eigener Admin mit 2FA; Alltags-Account ohne Admin-Rechte.
- [ ] 2FA für alle Admin-Konten erzwingen.
- [ ] Auto-Block nach wiederholten Fehlversuchen.
- [ ] Firewall: nur LAN und VPN-Bereich (bei Tailscale `100.64.0.0/10`) erlauben.
- [ ] SSH, Telnet, FTP und SMB1 aus; HTTP auf HTTPS umleiten. → `nas.exposure-lan`
- [ ] Automatische Sicherheitsupdates; ungenutzte Pakete entfernen.
- [ ] Tägliche, **unveränderliche** Snapshots. → `nas.snapshot.age`
- [ ] Verschlüsseltes Backup an einen zweiten Ort. → `nas.backup.age`
- [ ] Security Advisor ohne offene Befunde.

## 3. Router (Beispiel FRITZ!Box)

- [ ] Firmware aktuell, automatische Updates. → `net.fritz.firmware`
- [ ] Starkes Admin-Passwort, Anmeldung mit Benutzername.
- [ ] UPnP-Portfreigaben aus. → `net.fritz.upnp`
- [ ] Keine IPv4-/IPv6-Freigaben, kein „Exposed Host“. → `net.fritz.ipv6-exposure`
- [ ] Fernzugriff aus dem Internet aus, sofern nicht gebraucht. → `net.fritz.remote-access`
- [ ] WPA3 (bzw. WPA2/WPA3), WPS aus, Gastnetz für Besuch und IoT.
- [ ] Eigener Router-Benutzer nur für homeguard (TR-064).

## 4. Nicht vertrauenswürdige Netze (`trusted: false`)

- [ ] Netzwerkprofil des PCs auf „Öffentlich“.
- [ ] VPN immer an; Zugriff auf Heim-Dienste nur darüber.
- [ ] Optional: eigener Router hinter dem fremden Router, dann wird das Netz kontrollierbar.
- [ ] Optional: DNS-Filter auf Geräteebene. → `net.dns-filter`

## 5. PC (Beispiel Windows)

- [ ] BitLocker an, Wiederherstellungsschlüssel offline. → `pc.bitlocker`
- [ ] Defender und Firewall aktiv. → `pc.defender`
- [ ] Alltags-Account ohne Admin-Rechte. → `pc.daily-user-not-admin`
- [ ] Automatische Updates. → `pc.os-patch`
- [ ] Browser-Erweiterungen ausmisten. → `pc.browser-extensions`
- [ ] Backup nach 3-2-1.
- [ ] Commits signieren, SSH-Key mit Passphrase.

## 6. Websites

- [ ] HTTPS erzwingen, HSTS, Security-Header (per CDN-Regel oder `.htaccess`). → `web.headers`
- [ ] Deploy nur aus CI, Zugangsdaten nur als CI-Secret, `main` geschützt. → `gh.rulesets`
- [ ] CAA-Record, SPF und DMARC – auch für Domains ohne Mailversand (`v=spf1 -all`, DMARC `p=reject`). → `dns.caa`, `dns.email-auth`

## 7. Köder

- [ ] Canary-Tokens erzeugen, die direkt an dein Postfach alarmieren, und plausibel benannt ablegen.
- [ ] Jeden Köder einmal selbst auslösen und prüfen, dass der Alarm ankommt.
- [ ] Namen und Orte nur im privaten Config-Repo notieren.
