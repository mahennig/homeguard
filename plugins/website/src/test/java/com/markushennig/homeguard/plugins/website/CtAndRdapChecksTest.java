package com.markushennig.homeguard.plugins.website;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@WireMockTest
class CtAndRdapChecksTest {

    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private final TestContext ctx = TestContext.of(Clock.fixed(NOW, ZoneOffset.UTC)).withHttp(WebsiteTestSupport.http());

    private static Sources sources(WireMockRuntimeInfo wm) {
        return new Sources(wm.getHttpBaseUrl(), wm.getHttpBaseUrl() + "/rdap");
    }

    private static String rdap(String expiration, String status) {
        return """
                {"objectClassName":"domain","ldhName":"EXAMPLE.CO.UK",
                 "status":[%s],
                 "events":[{"eventAction":"registration","eventDate":"2015-01-01T00:00:00Z"},
                           {"eventAction":"expiration","eventDate":"%s"}],
                 "nameservers":[{"ldhName":"NS2.EXAMPLE.NET."},{"ldhName":"ns1.example.net"}]}
                """.formatted(status, expiration);
    }

    @Test
    void ctSnapshotMergesApexAndSubdomainQueriesBySerial(WireMockRuntimeInfo wm) throws Exception {
        String cert = """
                [{"issuer_name":"C=US, O=Let's Encrypt, CN=R11","name_value":"example.co.uk\\nwww.example.co.uk",
                  "serial_number":"0A1B","not_before":"2026-11-01T00:00:00"}]""";
        String sub = """
                [{"issuer_name":"C=US, O=Let's Encrypt, CN=R11","name_value":"www.example.co.uk",
                  "serial_number":"0a1b","not_before":"2026-11-01T00:00:00"},
                 {"issuer_name":"C=US, O=Evil CA, CN=Evil","name_value":"mail.example.co.uk",
                  "serial_number":"ff01","not_before":"2026-11-30T00:00:00"}]""";
        wm.getWireMock().register(get(urlPathEqualTo("/")).withQueryParam("q", equalTo("example.co.uk"))
                .willReturn(aResponse().withBody(cert)));
        wm.getWireMock().register(get(urlPathEqualTo("/")).withQueryParam("q", equalTo("%.example.co.uk"))
                .willReturn(aResponse().withBody(sub)));

        JsonNode snapshot = ((CheckOutcome.Snapshot) new CtNewCertsCheck(sources(wm))
                .run(WebsiteTestSupport.asset("www.example.co.uk"), ctx)).content();

        assertThat(snapshot.get("certificates")).hasSize(2);
        assertThat(snapshot.get("certificates").get(0).get("issuer").asString()).isEqualTo("Let's Encrypt R11");
        assertThat(snapshot.get("certificates").get(0).get("names").toString())
                .isEqualTo("[\"example.co.uk\",\"www.example.co.uk\"]");
        assertThat(snapshot.get("certificates").get(1).get("serial").asString()).isEqualTo("ff01");
        wm.getWireMock().verifyThat(getRequestedFor(urlPathEqualTo("/")).withQueryParam("exclude", equalTo("expired")));
    }

    @Test
    void domainExpiryUsesRdapExpirationOfRegistrableDomain(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse()
                .withHeader("Content-Type", "application/rdap+json")
                .withBody(rdap("2026-12-20T00:00:00Z", "\"client transfer prohibited\""))));
        var check = new DomainExpiryCheck(new RdapClient(sources(wm)));

        var outcome = (CheckOutcome.Posture) check.run(WebsiteTestSupport.asset("www.example.co.uk"), ctx);

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).contains("2026-12-20").contains("19 days");
    }

    @Test
    void domainExpiryFailsShortlyBeforeExpiry(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse()
                .withBody(rdap("2026-12-03T00:00:00Z", ""))));

        assertThat(((CheckOutcome.Posture) new DomainExpiryCheck(new RdapClient(sources(wm)))
                .run(WebsiteTestSupport.asset("example.co.uk"), ctx)).status()).isEqualTo(Status.FAIL);
    }

    @Test
    void domainLockFailsWithoutTransferProhibited(WireMockRuntimeInfo wm) throws Exception {
        var check = new DomainLockCheck(new RdapClient(sources(wm)));
        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse()
                .withBody(rdap("2027-12-20T00:00:00Z", "\"active\", \"client transfer prohibited\""))));
        assertThat(((CheckOutcome.Posture) check.run(WebsiteTestSupport.asset("example.co.uk"), ctx)).status())
                .isEqualTo(Status.PASS);

        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse()
                .withBody(rdap("2027-12-20T00:00:00Z", "\"active\""))));
        var outcome = (CheckOutcome.Posture) check.run(WebsiteTestSupport.asset("example.co.uk"), ctx);
        assertThat(outcome.status()).isEqualTo(Status.FAIL);
        assertThat(outcome.fixHint()).contains("clientTransferProhibited");
    }

    @Test
    void domainLockAcceptsRegistryLock(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse()
                .withBody(rdap("2027-12-20T00:00:00Z",
                        "\"server delete prohibited\", \"server transfer prohibited\", \"server update prohibited\""))));

        var outcome = (CheckOutcome.Posture) new DomainLockCheck(new RdapClient(sources(wm)))
                .run(WebsiteTestSupport.asset("example.co.uk"), ctx);

        assertThat(outcome.status()).isEqualTo(Status.PASS);
        assertThat(outcome.message()).contains("registry");
    }

    @Test
    void tldWithoutRdapGivesUnknown(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse().withStatus(404)));

        assertThat(((CheckOutcome.Posture) new DomainLockCheck(new RdapClient(sources(wm)))
                .run(WebsiteTestSupport.asset("example.co.uk"), ctx)).status()).isEqualTo(Status.UNKNOWN);
    }

    @Test
    void nameserversCombineRegistryAndDnsView(WireMockRuntimeInfo wm) throws Exception {
        wm.getWireMock().register(get("/rdap/domain/example.co.uk").willReturn(aResponse()
                .withBody(rdap("2027-12-20T00:00:00Z", ""))));
        var dns = new FakeDns().add("example.co.uk", "NS", "ns1.example.net.", "ns2.example.net.");

        JsonNode snapshot = ((CheckOutcome.Snapshot) new DomainNameserversCheck(new RdapClient(sources(wm)), dns)
                .run(WebsiteTestSupport.asset("www.example.co.uk"), ctx)).content();

        assertThat(snapshot.get("registry").toString()).isEqualTo("[\"ns1.example.net\",\"ns2.example.net\"]");
        assertThat(snapshot.get("dns").toString()).isEqualTo("[\"ns1.example.net\",\"ns2.example.net\"]");
    }

    @Test
    void registrableDomainFollowsThePublicSuffixList() {
        assertThat(Domains.registrable("www.example.co.uk")).isEqualTo("example.co.uk");
        assertThat(Domains.registrable("blog.example.com")).isEqualTo("example.com");
        assertThat(Domains.registrable("example.test")).isEqualTo("example.test");
    }
}
