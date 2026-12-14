package com.markushennig.homeguard.plugins.synology;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Kind;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** {@code nas.exposure-lan}: only the expected TCP ports of the NAS are open on the LAN. Needs no credentials. */
@Singleton
public class LanExposureCheck implements Check {

    private static final Map<Integer, String> KNOWN = Map.of(21, "FTP", 22, "SSH", 23, "Telnet", 80, "HTTP",
            139, "NetBIOS", 445, "SMB", 548, "AFP", 873, "rsync", 5000, "DSM over HTTP", 5001, "DSM over HTTPS");

    private final PortScanner scanner;

    @Inject
    public LanExposureCheck(PortScanner scanner) {
        this.scanner = scanner;
    }

    @Override
    public String id() {
        return "nas.exposure-lan";
    }

    @Override
    public String plugin() {
        return "synology";
    }

    @Override
    public Area area() {
        return Area.NAS;
    }

    @Override
    public Kind kind() {
        return Kind.POSTURE;
    }

    @Override
    public String defaultSchedule() {
        return "10 6 * * *";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.HIGH;
    }

    @Override
    public boolean appliesTo(Asset asset) {
        return asset.is(Inventory.Nas.class) && asset.source(Inventory.Nas.class).lanIp() != null;
    }

    @Override
    public CheckOutcome run(Asset asset, CheckContext ctx) throws Exception {
        Inventory.Nas nas = asset.source(Inventory.Nas.class);
        int maxPort = Math.min(ctx.settings().intParam("max_port", 10_000), 65_535);
        var ports = new TreeSet<>(nas.expectedLanPorts());
        IntStream.rangeClosed(1, maxPort).forEach(ports::add);

        SortedSet<Integer> open = scanner.open(nas.lanIp(), ports);
        if (open.isEmpty()) {
            return CheckOutcome.posture(Status.UNKNOWN, nas.name() + " has no open port; it is probably off or unreachable",
                    "Check lan_ip in the inventory and whether the hub can reach the NAS.");
        }
        var unexpected = new TreeSet<>(open);
        nas.expectedLanPorts().forEach(unexpected::remove);
        if (unexpected.isEmpty()) {
            return CheckOutcome.pass("Only expected ports are open on " + nas.name() + ": " + describe(open));
        }
        return CheckOutcome.fail("Unexpected open ports on " + nas.name() + ": " + describe(unexpected),
                "Turn the service off in DSM (Control Panel) or block it in the DSM firewall. If it is intended, add the "
                        + "port to expected_lan_ports.");
    }

    private static String describe(SortedSet<Integer> ports) {
        return ports.stream().map(p -> KNOWN.containsKey(p) ? p + " (" + KNOWN.get(p) + ")" : String.valueOf(p))
                .collect(Collectors.joining(", "));
    }
}
