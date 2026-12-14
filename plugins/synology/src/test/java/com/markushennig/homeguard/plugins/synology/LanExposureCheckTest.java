package com.markushennig.homeguard.plugins.synology;

import static org.assertj.core.api.Assertions.assertThat;

import com.markushennig.homeguard.core.check.Area;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.testing.TestContext;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class LanExposureCheckTest {

    /** Pretends that the given ports are open; nothing is scanned. */
    private static final class FakeScanner extends PortScanner {
        private final List<Integer> openPorts;
        private Collection<Integer> scanned;

        FakeScanner(Integer... openPorts) {
            this.openPorts = List.of(openPorts);
        }

        @Override
        public SortedSet<Integer> open(String host, Collection<Integer> ports) {
            scanned = ports;
            var result = new TreeSet<>(openPorts);
            result.retainAll(ports);
            return result;
        }
    }

    private static Asset nas(String ip) {
        return new Asset("nas:nas", Area.NAS, "synology", "nas", Map.of(),
                new Inventory.Nas("nas", "synology", "home", ip, List.of(445, 5001, 32400), null, null));
    }

    private static CheckOutcome.Posture run(PortScanner scanner) throws Exception {
        var check = new LanExposureCheck(scanner);
        assertThat(check.appliesTo(nas("192.0.2.10"))).isTrue();
        return (CheckOutcome.Posture) check.run(nas("192.0.2.10"), TestContext.of(Clock.systemUTC()));
    }

    @Test
    void expectedPortsPass() throws Exception {
        var scanner = new FakeScanner(445, 5001, 32400);

        assertThat(run(scanner).status()).isEqualTo(Status.PASS);
        assertThat(scanner.scanned).as("expected ports above max_port are scanned too").hasSize(10_001).contains(32400);
    }

    @Test
    void unexpectedPortsFailAndAreNamed() throws Exception {
        var outcome = run(new FakeScanner(22, 445, 5000, 5001, 8123));

        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.message()).endsWith(": 22 (SSH), 5000 (DSM over HTTP), 8123");
    }

    @Test
    void unreachableNasIsUnknown() throws Exception {
        assertThat(run(new FakeScanner()).status()).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void doesNotApplyWithoutLanIp() {
        assertThat(new LanExposureCheck(new FakeScanner()).appliesTo(nas(null))).isFalse();
    }

    @Test
    void scannerFindsOpenPortsOnLoopback() throws Exception {
        int closedPort;
        try (var closed = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = closed.getLocalPort();
        }
        try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            assertThat(new PortScanner().open("127.0.0.1", List.of(server.getLocalPort(), closedPort)))
                    .containsExactly(server.getLocalPort());
        }
    }
}
