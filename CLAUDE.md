# CLAUDE.md – Regeln für homeguard

## Kontext
Persönlicher Security-Hub, siehe README.md und ARCHITECTURE.md. Arbeite den BACKLOG.md story-weise ab; eine Story pro Branch.

## Stack
- Java 21, Quarkus, Maven Multi-Modul (`core`, `plugins/*`, `app`)
- PostgreSQL mit Flyway; Tests mit Testcontainers bzw. Quarkus Dev Services
- Qute für Mails und Dashboard

## Harte Regeln
1. **Read-only:** Kein Code darf Zielsysteme verändern. Einzige Ausnahme ist `net.fritz.public-ip` (setzt `HOME_PUBLIC_IP`). Neue schreibende Zugriffe nur nach Rückfrage.
2. **Keine Secrets im Repo:** `config/inventory.yaml`, `.env` und alles unter `secrets/` stehen in `.gitignore`. Secrets nie loggen, auch nicht im Debug-Level.
3. **Keine DSM-Admin-Credentials** im Code oder in Beispielen (ADR-2).
4. **Kein Auto-Fix** (ADR-6). Checks liefern nur Status, Diff und Fix-Hinweis.
5. Jeder neue Check bekommt einen Eintrag in CHECKS.md und mindestens einen Test mit gemockter Quelle (WireMock o. ä.).
6. Externe Aufrufe mit Timeout, Retry mit Backoff und Rate-Limit-Beachtung (crt.sh, HIBP, GitHub).
7. Snapshots normalisieren: sortieren, Zeitstempel und volatile Felder entfernen.

## Konventionen
- Check-IDs: `<bereich>.<thema>[.<detail>]`, z. B. `web.tls.expiry`.
- Paketstruktur: `com.markushennig.homeguard.<modul>`.
- Commits: Conventional Commits; Commit-Autor ist der Maintainer über die lokale git-Konfiguration.
- Sprache: Code und Kommentare Englisch, Doku vorerst Deutsch.

## Testen
- `mvn verify` muss grün sein, bevor eine Story als fertig gilt.
- Keine Tests gegen echte Assets; Integrationstests nur gegen Container oder Mocks.
