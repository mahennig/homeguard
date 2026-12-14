package com.markushennig.homeguard.plugins.website;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.testing.TestContext;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class DnsChecksTest {

    private final TestContext ctx = TestContext.of(Clock.systemUTC());
    private final FakeDns dns = new FakeDns();

    private CheckOutcome.Posture emailAuth() throws Exception {
        return (CheckOutcome.Posture) new EmailAuthCheck(dns).run(WebsiteTestSupport.asset("example.test"), ctx);
    }

    @Test
    void recordsSnapshotIsTheUnionOfBothResolvers() throws Exception {
        dns.add("example.test", "A", "192.0.2.1").add("example.test", "NS", "ns1.example.net.")
                .addOnly("9.9.9.9", "example.test", "A", "192.0.2.1", "192.0.2.2");

        JsonNode snapshot = ((CheckOutcome.Snapshot) new DnsRecordsCheck(dns).run(WebsiteTestSupport.asset("example.test"), ctx))
                .content();

        assertThat(snapshot.get("A").toString()).isEqualTo("[\"192.0.2.1\",\"192.0.2.2\"]");
        assertThat(snapshot.get("NS").toString()).isEqualTo("[\"ns1.example.net.\"]");
        assertThat(snapshot.has("MX")).isFalse();
    }

    @Test
    void oneFailingResolverIsToleratedBothFailingIsAnError() throws Exception {
        dns.add("example.test", "A", "192.0.2.1");
        dns.down.add("1.1.1.1");
        assertThat(((CheckOutcome.Snapshot) new DnsRecordsCheck(dns).run(WebsiteTestSupport.asset("example.test"), ctx))
                .content().get("A").size()).isEqualTo(1);

        dns.down.add("9.9.9.9");
        assertThatThrownBy(() -> new DnsRecordsCheck(dns).run(WebsiteTestSupport.asset("example.test"), ctx))
                .isInstanceOf(IOException.class);
    }

    @Test
    void emailAuthPassesWithSpfAndEnforcingDmarc() throws Exception {
        dns.add("example.test", "TXT", "v=spf1 include:_spf.mail.example -all", "google-site-verification=x")
                .add("example.test", "MX", "10 mx.mail.example.")
                .add("_dmarc.example.test", "TXT", "v=DMARC1; p=quarantine; rua=mailto:d@example.test");

        assertThat(emailAuth().status()).isEqualTo(Status.PASS);
    }

    @Test
    void emailAuthFailsWithoutSpfAndDmarc() throws Exception {
        var outcome = emailAuth();

        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.message()).contains("no SPF record").contains("no DMARC record");
        assertThat(outcome.fixHint()).contains("v=spf1 -all");
    }

    @Test
    void emailAuthWarnsOnMonitoringOnlyDmarc() throws Exception {
        dns.add("example.test", "TXT", "v=spf1 mx -all").add("example.test", "MX", "10 mx.example.test.")
                .add("_dmarc.example.test", "TXT", "v=DMARC1; p=none");

        var outcome = emailAuth();

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).contains("DMARC policy is none");
    }

    @Test
    void nonSendingDomainNeedsRejectPolicy() throws Exception {
        dns.add("example.test", "TXT", "v=spf1 -all").add("_dmarc.example.test", "TXT", "v=DMARC1; p=quarantine");
        assertThat(emailAuth().status()).isEqualTo(Status.WARN);

        dns.add("_dmarc.example.test", "TXT", "v=DMARC1; p=reject");
        assertThat(emailAuth().status()).isEqualTo(Status.PASS);
    }

    @Test
    void spfPlusAllFails() throws Exception {
        dns.add("example.test", "TXT", "v=spf1 +all").add("_dmarc.example.test", "TXT", "v=DMARC1; p=reject");

        assertThat(emailAuth().message()).contains("+all");
    }

    @Test
    void caaWarnsWhenMissingAndPassesWithIssueTag() throws Exception {
        var check = new CaaCheck(dns);
        var site = WebsiteTestSupport.site("example.test", "github-pages", "cloudflare", List.of("/"));

        var missing = (CheckOutcome.Posture) check.run(WebsiteTestSupport.asset(site), ctx);
        assertThat(missing.status()).isEqualTo(Status.WARN);
        assertThat(missing.fixHint()).contains("pki.goog");

        dns.add("example.test", "CAA", "0 issue \"letsencrypt.org\"");
        assertThat(((CheckOutcome.Posture) check.run(WebsiteTestSupport.asset(site), ctx)).status()).isEqualTo(Status.PASS);
    }
}
