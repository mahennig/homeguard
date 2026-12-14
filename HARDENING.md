# Hardening – generic checklist

Harden first, then monitor. The order follows typical risk. Many items name the check ID that verifies them automatically later.

Tip: copy this list into your private config repo and add your specific systems.

## 1. Accounts (biggest risk)

- [ ] Password manager, a unique password everywhere.
- [ ] **Main email account:** passkey or hardware key, recovery details up to date, remove unknown sessions and third-party apps.
- [ ] **Domain registrar:** 2FA and transfer lock. Whoever controls the registrar controls the domain. → `domain.lock`
- [ ] **DNS/CDN provider (e.g. Cloudflare):** 2FA, delete unused API tokens. → `cf.audit`
- [ ] **GitHub:** passkey, delete old SSH keys and tokens, fine-grained tokens with an expiry date. → `gh.ssh-keys`
- [ ] **Web host:** 2FA, FTPS/SFTP only, credentials only as CI secrets.
- [ ] **VPN (e.g. Tailscale):** device approval on, key expiry disabled only for servers. → `ts.device-approval`
- [ ] Recovery codes for all accounts stored offline.
- [ ] **Separate alert account** for homeguard (2FA, app password for SMTP only). → ADR-5

## 2. NAS (Synology example)

- [ ] No relay service (QuickConnect or similar), no port forwarding on the router, remote access only via VPN. → `ext.home.ports`, `net.fritz.port-forwards`
- [ ] Default `admin` disabled; your own admin account with 2FA; everyday account without admin rights.
- [ ] 2FA enforced for all admin accounts.
- [ ] Auto block after repeated failed logins.
- [ ] Firewall: allow only the LAN and the VPN range (for Tailscale `100.64.0.0/10`).
- [ ] SSH, Telnet, FTP and SMB1 off; redirect HTTP to HTTPS. → `nas.exposure-lan`
- [ ] Automatic security updates; remove unused packages.
- [ ] Daily **immutable** snapshots. → `nas.snapshot.age`
- [ ] Encrypted backup to a second location. → `nas.backup.age`
- [ ] Security Advisor without open findings.

## 3. Router (FRITZ!Box example)

- [ ] Firmware up to date, automatic updates. → `net.fritz.firmware`
- [ ] Strong admin password, login with username.
- [ ] UPnP port forwarding off. → `net.fritz.upnp`
- [ ] No IPv4/IPv6 port openings, no "exposed host". → `net.fritz.ipv6-exposure`
- [ ] Access from the internet off unless needed. → `net.fritz.remote-access`
- [ ] WPA3 (or WPA2/WPA3), WPS off, guest network for visitors and IoT.
- [ ] Dedicated router user for homeguard (TR-064).

## 4. Untrusted networks (`trusted: false`)

- [ ] Set the PC's network profile to "Public".
- [ ] VPN always on; reach home services only through it.
- [ ] Optional: your own router behind the third-party router, which makes the network controllable.
- [ ] Optional: DNS filter at device level. → `net.dns-filter`

## 5. PC (Windows example)

- [ ] BitLocker on, recovery key stored offline. → `pc.bitlocker`
- [ ] Defender and firewall active. → `pc.defender`
- [ ] Everyday account without admin rights. → `pc.daily-user-not-admin`
- [ ] Automatic updates. → `pc.os-patch`
- [ ] Clean up browser extensions. → `pc.browser-extensions`
- [ ] Backup following 3-2-1.
- [ ] Sign commits, SSH key with a passphrase.

## 6. Websites

- [ ] Enforce HTTPS, HSTS, security headers (via CDN rule or `.htaccess`). → `web.headers`
- [ ] Deploy only from CI, credentials only as CI secrets, `main` protected. → `gh.rulesets`
- [ ] CAA record, SPF and DMARC – also for domains that send no mail (`v=spf1 -all`, DMARC `p=reject`). → `dns.caa`, `dns.email-auth`

## 7. Canaries

- [ ] Create canary tokens that alert your inbox directly, and give them plausible names.
- [ ] Trigger each canary once yourself and check that the alert arrives.
- [ ] Record names and locations only in the private config repo.
