# Security Policy

## Schwachstellen melden

Bitte **keine öffentlichen Issues** für Sicherheitslücken. Nutze stattdessen GitHubs private Meldung: Tab **Security → Report a vulnerability**.

Hilfreich sind: betroffene Version, Schritte zur Reproduktion, erwartete und tatsächliche Auswirkung.

Du bekommst innerhalb von 7 Tagen eine erste Rückmeldung.

## Unterstützte Versionen

Sicherheitsfixes gibt es für das jeweils neueste Release.

## Hinweise für Nutzer

- Deine `inventory.yaml`, Secrets, Köder-Details und Watchdog-Läufe gehören in private Repos (siehe CONFIGURATION.md).
- Pinne das Container-Image auf einen Digest und den Watchdog-Workflow auf einen Tag oder Commit-Hash.
