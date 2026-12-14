package com.markushennig.homeguard.plugins.fritzbox;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * {@code net.fritz.public-ip} (plugin {@code watchdog-sync}): reads the public IPv4 of the home site's FRITZ!Box via
 * TR-064 and writes it to the repo variable {@code HOME_PUBLIC_IP} of the private watchdog repo when it changed. The
 * only write access in homeguard (ADR-1). Applies to the first trusted site with a FRITZ!Box.
 */
@Singleton
public class PublicIpSyncCheck implements Check {

    public static final String VARIABLE = "HOME_PUBLIC_IP";
    static final String SERVICE_IP = "urn:dslforum-org:service:WANIPConnection:1";
    static final String CONTROL_IP = "/upnp/control/wanipconnection1";
    static final String SERVICE_PPP = "urn:dslforum-org:service:WANPPPConnection:1";
    static final String CONTROL_PPP = "/upnp/control/wanpppconn1";
    private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");

    private final String githubApi;

    public PublicIpSyncCheck() {
        this("https://api.github.com");
    }

    public PublicIpSyncCheck(String githubApi) {
        this.githubApi = githubApi;
    }

    @Override
    public String id() {
        return "net.fritz.public-ip";
    }

    @Override
    public String plugin() {
        return "watchdog-sync";
    }

    @Override
    public Area area() {
        return Area.NETWORK;
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "*/15 * * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.MEDIUM;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Site.class) && asset.source(Inventory.Site.class).trusted()
                && asset.source(Inventory.Site.class).router().isFritzbox();
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        Inventory inventory = ctx.inventory();
        Optional<Inventory.Site> home = inventory.sites().stream()
                .filter(s -> s.trusted() && s.router().isFritzbox()).findFirst();
        if (home.isEmpty() || !home.get().id().equals(asset.name())) {
            return CheckOutcome.posture(Status.UNKNOWN, "Not the home site; the public IP is synced for "
                    + home.map(Inventory.Site::id).orElse("no site"), null);
        }
        var watchdog = inventory.accounts().githubAccount().map(Inventory.Github::watchdog)
                .orElseThrow(() -> new IllegalStateException("accounts.github.watchdog is not configured"));

        Inventory.Router router = home.get().router();
        var tr064 = new Tr064Client(ctx.http(), router.host(), router.user(), ctx.secrets().resolve(router.password()));
        String ip = readExternalIp(tr064);
        if (ip == null) {
            return CheckOutcome.warn("The router reports no public IPv4 address",
                    "Check the internet connection. With DS-Lite or carrier-grade NAT there is no public IPv4: "
                            + "the watchdog port scan then has no target.");
        }
        InetAddress address = InetAddress.getByName(ip);
        if (!(address instanceof Inet4Address) || address.isSiteLocalAddress() || isCgnat(address)
                || address.isLoopbackAddress() || address.isLinkLocalAddress()) {
            return CheckOutcome.warn("The router's WAN address " + ip + " is not public (double NAT or CGNAT?)",
                    "Put the FRITZ!Box directly on the modem or ask the provider for a public IPv4 address; "
                            + "otherwise the external port scan does not reach your connection.");
        }

        var variables = new GithubVariables(ctx.http(), githubApi, watchdog.repo(), ctx.secrets().resolve(watchdog.token()));
        Optional<String> current = variables.get(VARIABLE);
        if (current.isPresent() && current.get().equals(ip)) {
            return CheckOutcome.pass(VARIABLE + " in " + watchdog.repo() + " is up to date");
        }
        variables.set(VARIABLE, ip, current.isPresent());
        ctx.log().infof("%s in %s updated", VARIABLE, watchdog.repo());
        return CheckOutcome.pass(VARIABLE + " in " + watchdog.repo() + " updated"
                + (current.isPresent() ? " (the public IP changed)" : " (variable created)"));
    }

    /** WANIPConnection first, then WANPPPConnection (PPPoE lines). */
    static String readExternalIp(Tr064Client tr064) throws IOException, InterruptedException {
        for (String[] service : new String[][] {{CONTROL_IP, SERVICE_IP}, {CONTROL_PPP, SERVICE_PPP}}) {
            try {
                Map<String, String> out = tr064.call(service[0], service[1], "GetExternalIPAddress");
                String ip = out.getOrDefault("NewExternalIPAddress", "").trim();
                if (IPV4.matcher(ip).matches() && !ip.equals("0.0.0.0")) {
                    return ip;
                }
            } catch (IOException e) {
                if (e.getMessage() != null && e.getMessage().contains("authentication failed")) {
                    throw e;
                }
            }
        }
        return null;
    }

    private static boolean isCgnat(InetAddress address) {
        byte[] b = address.getAddress();
        return (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64; // 100.64.0.0/10
    }
}
