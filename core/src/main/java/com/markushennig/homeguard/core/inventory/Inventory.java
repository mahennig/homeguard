package com.markushennig.homeguard.core.inventory;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.secret.SecretRef;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * Typed view of {@code inventory.yaml}. The schema ({@code config/inventory.schema.json}) is the source of truth;
 * only fields the hub uses are modelled here. Secrets are {@link SecretRef}s, never values.
 */
public record Inventory(
        int version,
        Owner owner,
        Alerts alerts,
        Plugins plugins,
        Map<String, CheckOverride> checks,
        List<Site> sites,
        Vpn vpn,
        List<Nas> nas,
        List<Pc> pcs,
        List<Website> websites,
        Accounts accounts) {

    public Inventory {
        checks = checks == null ? Map.of() : Map.copyOf(checks);
        sites = sites == null ? List.of() : List.copyOf(sites);
        nas = nas == null ? List.of() : List.copyOf(nas);
        pcs = pcs == null ? List.of() : List.copyOf(pcs);
        websites = websites == null ? List.of() : List.copyOf(websites);
        accounts = accounts == null ? new Accounts(null, null, null, null) : accounts;
    }

    public boolean pluginEnabled(String plugin) {
        return plugins.enabled().contains(plugin);
    }

    public Optional<Site> site(String id) {
        return sites.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    public record Owner(String timezone) {
        public ZoneId zone() {
            return ZoneId.of(timezone);
        }
    }

    public record Alerts(List<Channel> channels, Map<Severity, Delivery> routing, Schedules schedules,
            SecretRef heartbeatUrl) {

        public static final Map<Severity, Delivery> DEFAULT_ROUTING = Map.of(
                Severity.CRITICAL, Delivery.IMMEDIATE,
                Severity.HIGH, Delivery.DAILY,
                Severity.MEDIUM, Delivery.WEEKLY,
                Severity.LOW, Delivery.WEEKLY);

        public Alerts {
            channels = channels == null ? List.of() : List.copyOf(channels);
            var merged = new EnumMap<Severity, Delivery>(DEFAULT_ROUTING);
            if (routing != null) {
                merged.putAll(routing);
            }
            routing = Map.copyOf(merged);
            schedules = schedules == null ? new Schedules(null, null) : schedules;
        }

        public Delivery deliveryFor(Severity severity) {
            return routing.get(severity);
        }
    }

    public record Schedules(String daily, String weekly) {
        public Schedules {
            daily = daily == null ? "30 7 * * *" : daily;
            weekly = weekly == null ? "0 8 * * MON" : weekly;
        }
    }

    /** An alert channel. Currently only {@code mail}. */
    public record Channel(String type, Severity minSeverity, Smtp smtp, String to, String subjectPrefix) {
        public Channel {
            minSeverity = minSeverity == null ? Severity.LOW : minSeverity;
            subjectPrefix = subjectPrefix == null ? "[homeguard]" : subjectPrefix;
        }
    }

    public record Smtp(String host, int port, String username, SecretRef password, Boolean starttls) {
        public Smtp {
            starttls = starttls == null ? Boolean.TRUE : starttls;
        }
    }

    public record Plugins(List<String> enabled) {
        public Plugins {
            enabled = enabled == null ? List.of() : List.copyOf(enabled);
        }
    }

    public record Site(String id, String lan, boolean trusted, Router router) {
    }

    public record Router(String type, String host, String user, SecretRef password) {
        public boolean isFritzbox() {
            return "fritzbox".equals(type);
        }
    }

    /** Overlay VPN. Currently only {@code tailscale}. */
    public record Vpn(String type, String tailnet, SecretRef clientId, SecretRef clientSecret,
            List<String> expectedDevices) {
        public Vpn {
            expectedDevices = expectedDevices == null ? List.of() : List.copyOf(expectedDevices);
        }

        public boolean isTailscale() {
            return "tailscale".equals(type);
        }
    }

    public record Nas(String name, String type, String site, String lanIp, List<Integer> expectedLanPorts,
            Integer syslogPort, Map<String, CheckOverride> checks) {
        public Nas {
            expectedLanPorts = expectedLanPorts == null ? List.of() : List.copyOf(expectedLanPorts);
            checks = checks == null ? Map.of() : Map.copyOf(checks);
        }
    }

    public record Pc(String name, String os, List<String> sites, SecretRef agentTokenHash, Integer maxReportAgeDays,
            Map<String, CheckOverride> checks) {
        public Pc {
            sites = sites == null ? List.of() : List.copyOf(sites);
            maxReportAgeDays = maxReportAgeDays == null ? 7 : maxReportAgeDays;
            checks = checks == null ? Map.of() : Map.copyOf(checks);
        }
    }

    public record Website(String domain, Boolean enabled, String hosting, String proxy, String registrar, String repo,
            String deploy, List<String> deployWorkflows, List<String> paths, Map<String, CheckOverride> checks) {
        public Website {
            enabled = enabled == null ? Boolean.TRUE : enabled;
            proxy = proxy == null ? "none" : proxy;
            deployWorkflows = deployWorkflows == null ? List.of() : List.copyOf(deployWorkflows);
            paths = paths == null || paths.isEmpty() ? List.of("/") : List.copyOf(paths);
            checks = checks == null ? Map.of() : Map.copyOf(checks);
        }
    }

    public record Accounts(Hibp hibp, Github github, Cloudflare cloudflare, JsonNode manualReview) {
        public Optional<Github> githubAccount() {
            return Optional.ofNullable(github);
        }
    }

    public record Hibp(SecretRef apiKey, List<String> emails) {
        public Hibp {
            emails = emails == null ? List.of() : List.copyOf(emails);
        }
    }

    public record Github(String user, SecretRef token, Watchdog watchdog) {
    }

    public record Watchdog(String repo, SecretRef token) {
    }

    public record Cloudflare(SecretRef token, String user, List<String> zones) {
        public Cloudflare {
            zones = zones == null ? List.of() : List.copyOf(zones);
        }
    }
}
