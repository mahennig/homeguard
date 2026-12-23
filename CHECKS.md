# Check catalog

Type: **P** = posture (target state), **D** = detect (change against the baseline).
Severity is the default; it can be overridden per asset in the inventory.

## Websites

Applies to every entry under `websites` in the inventory.

| ID | Type | What | Source | Severity | Phase |
|---|---|---|---|---|---|
| `web.tls.expiry` | P | Certificate expires in < 14 days (WARN), < 3 days (FAIL) | TLS handshake | HIGH | 1 |
| `web.tls.config` | P | TLS 1.2+ only, valid chain, hostname matches | TLS handshake | MEDIUM | 1 |
| `web.headers` | P | HSTS, CSP, X-Content-Type-Options, Referrer-Policy, Permissions-Policy, X-Frame-Options or `frame-ancestors` | HTTP response | MEDIUM | 1 |
| `web.https-redirect` | P | HTTP redirects to HTTPS | HTTP | MEDIUM | 1 |
| `web.content` | D | Hash of HTML, JS and CSS for the configured `paths` | HTTPS crawl | CRITICAL | 1 |
| `web.script-sources` | D | All embedded script and iframe sources; a new third-party domain raises an alert | jsoup | CRITICAL | 1 |
| `web.uptime` | P | Reachable, status code 200 | HTTP | HIGH | 1 |
| `dns.records` | D | A, AAAA, CNAME, MX, NS, TXT, CAA | dnsjava, several resolvers | CRITICAL | 1 |
| `dns.email-auth` | P | SPF present, DMARC with `p=quarantine` or `reject`; for domains that send no mail: `v=spf1 -all` and DMARC `reject` | DNS | MEDIUM | 1 |
| `dns.caa` | P | CAA record restricts certificate authorities | DNS | LOW | 1 |
| `ct.new-certs` | D | New certificates for the domain and subdomains in Certificate Transparency logs | crt.sh | HIGH | 1 |
| `domain.expiry` | P | Domain expires in < 30 days | RDAP | HIGH | 1 |
| `domain.lock` | P | Status `clientTransferProhibited` (registrar lock) or `serverTransferProhibited` (registry lock) set | RDAP | HIGH | 1 |
| `domain.nameservers` | D | Nameservers changed (domain hijacking) | RDAP + DNS | CRITICAL | 1 |
| `web.deploy-correlation` | – | Not a check of its own: matches `web.content` diffs to successful deploy workflows | GitHub API | – | 1 |

Notes and parameters (set per check under `checks:` or per website, see CONFIGURATION.md):

- `web.tls.expiry`: `warn_days` (default 14), `fail_days` (default 3). Reads the certificate even if the chain is invalid.
- `web.tls.config`: validates against the JDK trust store with hostname verification. The JVM itself refuses TLS 1.0/1.1, so whether a server still *accepts* them is not probed; use an external scanner for that.
- `web.https-redirect`: no answer on port 80 counts as PASS (nobody can be served over plain HTTP); a redirect to HTTPS on another host is WARN.
- `web.headers`: missing HSTS is FAIL; an HSTS `max-age` below 180 days and every other missing header are WARN. The fix hint is a Cloudflare response header transform rule when `proxy: cloudflare`, `.htaccess` lines on `shared-hosting`, and a CDN note on `github-pages` (no custom headers there).
- `web.content`: per path, SHA-256 of the HTML and of every same-origin script and stylesheet it loads (at most 50 per page). Nonces, CSRF tokens and Cloudflare email obfuscation and beacon are removed before hashing. Third-party scripts are covered by `web.script-sources`.
- `web.script-sources`: third-party hosts of `<script src>` and `<iframe src>` (subdomains of the site count as first party). Only new hosts raise a finding; removals are accepted silently.
- `dns.*`: queried through the resolvers in `resolvers` (default `1.1.1.1, 9.9.9.9`), no cache. `dns.records` snapshots the union of their answers without TTLs; one failing resolver is tolerated.
- `dns.email-auth`: FAIL without SPF or DMARC, with several SPF/DMARC records or `+all`; WARN for `?all`, DMARC `p=none`, or a non-sending domain (`v=spf1 -all`) whose DMARC policy is not `reject`.
- `dns.caa`: WARN without a CAA `issue`/`issuewild` record; behind Cloudflare the hint lists the CAs Cloudflare uses.
- `ct.new-certs`, `domain.*`: work on the registrable domain (public suffix list), e.g. `example.co.uk` for `www.example.co.uk`. `ct.new-certs` lists unexpired certificates for the domain and its subdomains from crt.sh (rate limited to one request per 5 s); only new certificates raise a finding.
- `domain.expiry`: `warn_days` (default 30), `fail_days` (default 7). `domain.expiry` and `domain.lock` report UNKNOWN for TLDs without RDAP (or without a published expiry date). `domain.nameservers` combines the registry view (RDAP) and the DNS view (NS records).
- `web.deploy-correlation`: for websites with `repo` and `deploy` other than `manual`, a `web.content` change is EXPECTED if a workflow listed in `deploy_workflows` (by name or file name; on GitHub Pages without a list: the built-in "pages build and deployment") succeeded within `deploy_window_minutes` (default 30) before detection. The baseline is then accepted automatically and the change only appears in the weekly report. A failing GitHub API never suppresses the alert.
- `web.uptime`: requests the first of the website's `paths`, following redirects.

## External attack surface (watchdog)

| ID | Type | What | Source | Severity | Phase |
|---|---|---|---|---|---|
| `ext.home.ports` | P | Home connection: only `expected_open_ports` open, default none (top 1000 TCP) | nmap in the watchdog | CRITICAL | 1 |
| `ext.web.redundant` | P | `web.tls.expiry` and HTTPS status once more from outside | watchdog | HIGH | 1 |
| `ext.web.content` | D | SHA-256 of page bodies against `vars.CONTENT_HASHES` (raw, not normalized: pages with nonces or timestamps change every run) | watchdog | HIGH | 1 |
| `ext.hub.heartbeat` | P | Hub reports every 15 min | healthchecks.io | CRITICAL | 1 |

## Accounts

| ID | Type | What | Source | Severity | Phase |
|---|---|---|---|---|---|
| `acc.hibp` | D | New breaches for all email addresses in the inventory | HIBP API v3 | HIGH | 2 |
| `gh.ssh-keys` | D | SSH authentication and signing keys on the account | GitHub API | CRITICAL | 2 |
| `gh.deploy-keys` | D | Deploy keys per repo | GitHub API | CRITICAL | 2 |
| `gh.webhooks` | D | Webhooks per repo | GitHub API | CRITICAL | 2 |
| `gh.collaborators` | D | Collaborators per repo | GitHub API | CRITICAL | 2 |
| `gh.actions-secrets` | D | Names of Actions secrets per repo | GitHub API | HIGH | 2 |
| `gh.rulesets` | P | Default branch protected (pull request or required status check) | GitHub API | MEDIUM | 2 |
| `gh.repo-security` | P | Secret scanning, push protection and Dependabot enabled | GitHub API | MEDIUM | 2 |
| `gh.gitleaks` | P | No secret in Git history | gitleaks in the watchdog | HIGH | 2 |
| `cf.dns` | D | DNS records in Cloudflare (adds non-public details to `dns.records`) | Cloudflare API | CRITICAL | 2 |
| `cf.settings` | P | SSL mode "Full (strict)", "Always Use HTTPS", HSTS, header transform rule present | Cloudflare API | MEDIUM | 2 |
| `cf.audit` | D | New audit log entries not made by your own account | Cloudflare API | CRITICAL | 2 |
| `ts.devices` | D | Devices in the tailnet | Tailscale API | CRITICAL | 2 |
| `ts.key-expiry` | P | Node keys expire in < 14 days; key expiry disabled only for servers | Tailscale API | MEDIUM | 2 |
| `ts.acl` | D | ACL policy changed | Tailscale API | HIGH | 2 |
| `ts.device-approval` | P | Device approval enabled | Tailscale API | HIGH | 2 |
| `acc.manual-review` | P | Quarterly confirmation: 2FA/passkey enabled for every account in `manual_review.items`; recovery codes kept offline | checklist in the weekly report | MEDIUM | 2 |

Notes for `acc.hibp` (plugin `hibp`): one request per address, at most one every 7 s, so about 40 addresses fit into the check's 5 min timeout. The result is kept in memory for 20 hours: a tighter schedule sends no extra requests, only a restart does. Breaches that already exist on the first run become the baseline without a finding; breaches HIBP has not verified are marked `verified: false`.

Notes for `gh.*` (plugin `github`, asset `accounts.github`):

- The detect checks run hourly, `gh.rulesets` and `gh.repo-security` daily, over every repository the account owns and the token can see. If one repository cannot be read, the whole check is an ERROR instead of an incomplete snapshot.
- Keys are stored as SHA-256 fingerprints, as shown by GitHub. Webhook URLs often contain a secret, so only the host and a hash of the URL are stored. Actions secrets: names only; GitHub never returns values, so a changed value is not detected.
- `gh.collaborators` leaves out the owner. Organization repositories are not covered.
- `gh.rulesets` accepts a ruleset or classic branch protection. `gh.repo-security` requires secret scanning and push protection for public repositories only, Dependabot alerts for all. Both skip archived repositories and forks.
- Token: fine-grained PAT for **all repositories**, read-only: Metadata, Administration, Webhooks, Secrets.

Notes for `cf.*` (plugin `cloudflare`, asset `accounts.cloudflare`, all `zones` in one run):

- `cf.dns`: name, type, content, priority, TTL and proxy state of every record, including the origin addresses that are hidden from public DNS. Runs every 15 minutes.
- `cf.settings`: SSL mode "Full (strict)" (off or "Flexible" is FAIL, anything else WARN), "Always Use HTTPS", HSTS of at least 180 days, and an enabled response header transform rule. HSTS also counts if a transform rule sets `Strict-Transport-Security`.
- `cf.audit`: entries of the last 30 days whose actor is not `accounts.cloudflare.user`, hourly. An attacker using your own login or API token is not recognized as foreign. Actor IP addresses are not stored.
- Token, read-only: Zone, Zone Settings, DNS and Transform Rules for your zones; Account Settings (audit log) for your account.

Notes for `ts.*` (plugin `tailscale`, asset `vpn`):

- `ts.devices`: name, owner, OS, tags and approval state per device; `expected` tells whether the name is listed in `vpn.expected_devices`. Addresses, versions and "last seen" are left out. Runs every 15 minutes.
- `ts.key-expiry`: `warn_days` (default 14). Key expiry may be disabled for tagged devices, for every `nas` in the inventory and for the names in `servers`. Devices shared into the tailnet are skipped.
- `ts.acl`: the complete policy as JSON; a change that only reorders rules is not detected (this matters for `ssh` rules only).
- OAuth client scopes, all read-only: `devices:core:read`, `policy_file:read`, `feature_settings:read`.

## Network

| ID | Type | What | Source | Severity | Phase |
|---|---|---|---|---|---|
| `net.fritz.firmware` | P | FRITZ!OS up to date (installed vs. available version) | TR-064 | MEDIUM | 2 |
| `net.fritz.port-forwards` | P | No IPv4 port forwards | TR-064 | CRITICAL | 2 |
| `net.fritz.ipv6-exposure` | P | No IPv6 port openings or "exposed host" | TR-064 | CRITICAL | 2 |
| `net.fritz.upnp` | P | UPnP port forwarding by devices disabled | TR-064 | HIGH | 2 |
| `net.fritz.remote-access` | P | Router access from the internet (MyFRITZ!) off | TR-064 | HIGH | 2 |
| `net.fritz.hosts` | D | Devices on the site's LAN (MAC, name); unknown device raises an alert | TR-064 host list | HIGH | 2 |
| `net.fritz.public-ip` | P | Reads the public IP and sets `HOME_PUBLIC_IP` in the private watchdog repo | TR-064 | MEDIUM | 1 |
| `net.untrusted.hosts` | D | Devices on LANs with `trusted: false`, from the PC's ARP cache | PC agent (`arp_cache`) | MEDIUM | 3 |
| `net.dns-filter` | P | DNS filter active (if set up) | test lookup of a blocked domain | LOW | 3 |

`net.fritz.public-ip` belongs to the plugin `watchdog-sync` and runs every 15 minutes on the first trusted site with a FRITZ!Box. It reads the WAN address via TR-064 (`WANIPConnection`, then `WANPPPConnection`, digest authentication, port 49000) and writes `HOME_PUBLIC_IP` only when the value changed: the only write access in homeguard (ADR-1), with a token that may write variables of the watchdog repo only. A private, CGNAT (`100.64.0.0/10`) or missing address is reported as WARN and never written.

## NAS (without admin credentials, see ADR-2)

| ID | Type | What | Source | Severity | Phase |
|---|---|---|---|---|---|
| `nas.login.foreign-ip` | D | Successful login from an IP outside the site LAN and the tailnet `100.64.0.0/10` | syslog | CRITICAL | 2 |
| `nas.login.failures` | D | > 5 failed logins within 10 min | syslog | HIGH | 2 |
| `nas.user-created` | D | New user, or a user added to `administrators` | syslog | CRITICAL | 2 |
| `nas.package-change` | D | Package installed or removed | syslog | HIGH | 2 |
| `nas.backup.age` | P | Last successful Hyper Backup < 26 h ago | syslog | HIGH | 2 |
| `nas.snapshot.age` | P | Last snapshot < 26 h ago | syslog | HIGH | 2 |
| `nas.exposure-lan` | P | Only expected services open (e.g. DSM HTTPS 5001, SMB 445); no SSH 22, Telnet 23, HTTP 5000 or FTP 21 | TCP connect scan from the hub against the LAN IP | HIGH | 2 |
| `nas.manual-review` | P | Quarterly confirmation: `admin` disabled, 2FA enforced, auto block on, firewall rules, QuickConnect off, auto update on, Security Advisor clean | checklist in the weekly report | MEDIUM | 2 |

The LAN subnet comes from `sites[].lan` in the inventory.

`nas.exposure-lan` (plugin `synology`, needs `lan_ip`) tries TCP ports 1 to `max_port` (default 10000) once a day and fails for every open port that is not in `expected_lan_ports`. No open port at all is UNKNOWN, as the NAS is then probably off or filters the hub. UDP is not scanned. If the hub runs on the NAS itself, the DSM firewall may treat it differently from other devices on the LAN.

## Windows PC (osquery)

| ID | Type | What | osquery table | Severity | Phase |
|---|---|---|---|---|---|
| `pc.bitlocker` | P | System drive encrypted, protection on | `bitlocker_info` | HIGH | 3 |
| `pc.defender` | P | Antivirus and firewall active according to Security Center | `windows_security_center` | HIGH | 3 |
| `pc.admins` | D | Members of the local Administrators group (matched by SID) | `user_groups`, `groups`, `users` | CRITICAL | 3 |
| `pc.daily-user-not-admin` | P | Everyday account is not an admin | `user_groups`, `logged_in_users` | MEDIUM | 3 |
| `pc.autostart` | D | Autostart entries | `startup_items` | HIGH | 3 |
| `pc.services` | D | Services with start type "automatic" | `services` | HIGH | 3 |
| `pc.scheduled-tasks` | D | Scheduled tasks (outside Microsoft's default paths) | `scheduled_tasks` | HIGH | 3 |
| `pc.listening-ports` | D | Processes with open ports | `listening_ports` + `processes` | MEDIUM | 3 |
| `pc.programs` | D | Installed programs | `programs` | LOW | 3 |
| `pc.browser-extensions` | D | Chrome and Edge extensions | `chrome_extensions` | HIGH | 3 |
| `pc.os-patch` | P | Last Windows update < 35 days ago | `patches` | MEDIUM | 3 |
| `pc.tailscale` | P | Tailscale service running | `services` | MEDIUM | 3 |
| `pc.agent-freshness` | P | Last report younger than `max_report_age_days` | hub | LOW | 3 |

Notes for `pc.*` (plugin `windows-agent`, one asset per entry under `pcs`):

- The checks evaluate the latest report every 15 minutes. A query that failed on the PC makes its check an ERROR, never an empty result. Before the first report, posture checks are UNKNOWN and detect checks an ERROR.
- Version numbers in paths, the random suffix of per-user services (`CDPUserSvc_3f2a1`), and program and extension versions are removed, so ordinary updates raise no finding.
- `pc.listening-ports`, `pc.programs` and `pc.browser-extensions` only report additions. Ports from 49152 up are dynamic and shown as `dynamic`. A program that listens only now and then can be reported again each time it comes back.
- `pc.bitlocker` checks the drive in `drive` (default `C:`). `pc.os-patch`: `max_age_days` (default 35).
- `pc.daily-user-not-admin` warns if a logged-in user is a direct member of the local Administrators group.
- `pc.agent-freshness` uses the hub's receive time, not the PC's clock.
