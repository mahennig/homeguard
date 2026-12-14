package com.markushennig.homeguard.plugins.github;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.http.RequestMethod;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.CheckOutcome;
import com.markushennig.homeguard.core.check.Status;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.inventory.InventoryLoader;
import com.markushennig.homeguard.core.plan.AssetCatalog;
import com.markushennig.homeguard.core.testing.TestContext;
import java.time.Clock;
import java.time.Duration;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@WireMockTest
class GithubChecksTest {

    private static final String KEY_A = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIAAA";
    private static final String KEY_B = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIBBB";

    private static final Inventory INVENTORY = new InventoryLoader().parse("""
            version: 1
            owner: { timezone: UTC }
            alerts:
              channels:
                - type: mail
                  smtp: { host: smtp.example.com, port: 587, username: a@example.com, password: "${SMTP_PASSWORD}" }
                  to: you@example.com
            plugins: { enabled: [github] }
            accounts:
              github: { user: you, token: "${GITHUB_READONLY_TOKEN}" }
            """, "test");

    private static CheckOutcome run(GithubCheck check) throws Exception {
        Asset account = AssetCatalog.from(INVENTORY).stream().filter(check::appliesTo).findFirst().orElseThrow();
        assertThat(account.key()).isEqualTo("account:github");
        var http = HttpFetcher.builder().maxAttempts(1).requestTimeout(Duration.ofSeconds(5)).build();
        return check.run(account, TestContext.of(Clock.systemUTC()).withHttp(http).withInventory(INVENTORY)
                .withSecrets(ref -> "gh-token"));
    }

    private static JsonNode snapshot(GithubCheck check) throws Exception {
        return ((CheckOutcome.Snapshot) run(check)).content();
    }

    private static CheckOutcome.Posture posture(GithubCheck check) throws Exception {
        return (CheckOutcome.Posture) run(check);
    }

    private static GithubSource source(WireMockRuntimeInfo wm) {
        return new GithubSource(wm.getHttpBaseUrl());
    }

    private static void answer(WireMockRuntimeInfo wm, String path, int status, String body) {
        wm.getWireMock().register(get(urlPathEqualTo(path)).withHeader("Authorization", equalTo("Bearer gh-token"))
                .willReturn(aResponse().withStatus(status).withBody(body)));
    }

    private static String repo(String name, boolean isPrivate, boolean archived, boolean fork) {
        return "{\"full_name\":\"you/%s\",\"default_branch\":\"main\",\"private\":%s,\"archived\":%s,\"fork\":%s}"
                .formatted(name, isPrivate, archived, fork);
    }

    private static void repos(WireMockRuntimeInfo wm, String... repos) {
        answer(wm, "/user/repos", 200, "[" + String.join(",", repos) + "]");
    }

    @Test
    void sshKeysAreFingerprintsOfBothKinds(WireMockRuntimeInfo wm) throws Exception {
        answer(wm, "/users/you/keys", 200, "[{\"id\":1,\"key\":\"" + KEY_A + "\"}]");
        answer(wm, "/users/you/ssh_signing_keys", 200, "[{\"id\":2,\"title\":\"laptop\",\"key\":\"" + KEY_B + "\"}]");

        JsonNode keys = snapshot(new SshKeysCheck(source(wm))).get("keys");

        assertThat(keys.size()).isEqualTo(2);
        assertThat(keys.toString()).contains("SHA256:", "authentication", "signing", "laptop").doesNotContain("AAAAC3");
    }

    @Test
    void newDeployKeyChangesTheSnapshot(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("a", false, false, false), repo("b", true, false, false));
        answer(wm, "/repos/you/a/keys", 200, "[]");
        answer(wm, "/repos/you/b/keys", 200, "[]");
        JsonNode before = snapshot(new DeployKeysCheck(source(wm)));
        assertThat(before.get("deploy_keys").size()).isZero();

        answer(wm, "/repos/you/b/keys", 200,
                "[{\"id\":7,\"title\":\"ci\",\"read_only\":false,\"last_used\":\"2026-12-01T00:00:00Z\",\"key\":\"" + KEY_A + "\"}]");
        JsonNode key = snapshot(new DeployKeysCheck(source(wm))).get("deploy_keys").get(0);

        assertThat(key.get("repo").asString()).isEqualTo("you/b");
        assertThat(key.get("read_only").asBoolean()).isFalse();
        assertThat(key.has("last_used")).as("volatile").isFalse();
    }

    @Test
    void webhookUrlIsNeverStored(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("a", false, false, false));
        answer(wm, "/repos/you/a/hooks", 200, """
                [{"id":9,"active":true,"events":["push","issues"],"updated_at":"2026-12-01T00:00:00Z",
                  "config":{"url":"https://hooks.example.com/T0/s3cr3t","insecure_ssl":"0"}}]""");

        JsonNode hook = snapshot(new WebhooksCheck(source(wm))).get("webhooks").get(0);

        assertThat(hook.get("host").asString()).isEqualTo("hooks.example.com");
        assertThat(hook.get("events").toString()).isEqualTo("[\"issues\",\"push\"]");
        assertThat(hook.get("insecure_ssl").asBoolean()).isFalse();
        assertThat(hook.toString()).doesNotContain("s3cr3t").doesNotContain("updated_at");
    }

    @Test
    void collaboratorsLeaveOutTheOwner(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("a", false, false, false));
        answer(wm, "/repos/you/a/collaborators", 200,
                "[{\"login\":\"You\",\"role_name\":\"admin\"},{\"login\":\"other\",\"role_name\":\"write\"}]");

        assertThat(snapshot(new CollaboratorsCheck(source(wm))).toString())
                .isEqualTo("{\"collaborators\":[{\"login\":\"other\",\"repo\":\"you/a\",\"role\":\"write\"}]}");
    }

    @Test
    void actionsSecretsAreNamesOnly(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("a", false, false, false));
        answer(wm, "/repos/you/a/actions/secrets", 200,
                "{\"total_count\":1,\"secrets\":[{\"name\":\"DEPLOY\",\"updated_at\":\"2026-12-01T00:00:00Z\"}]}");

        assertThat(snapshot(new ActionsSecretsCheck(source(wm))).toString())
                .isEqualTo("{\"secrets\":[{\"name\":\"DEPLOY\",\"repo\":\"you/a\"}]}");
    }

    @Test
    void oneUnreadableRepositoryFailsTheCheck(WireMockRuntimeInfo wm) {
        repos(wm, repo("a", false, false, false), repo("b", false, false, false));
        answer(wm, "/repos/you/a/hooks", 200, "[]");
        answer(wm, "/repos/you/b/hooks", 403, "{}");

        assertThatThrownBy(() -> run(new WebhooksCheck(source(wm)))).hasMessageContaining("HTTP 403")
                .hasMessageContaining("/repos/you/b/hooks").hasMessageContaining("permission")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("gh-token"));
    }

    @Test
    void allPagesAreRead(WireMockRuntimeInfo wm) throws Exception {
        String full = IntStream.range(0, GithubApi.PAGE_SIZE).mapToObj(i -> repo("r" + i, false, false, false))
                .collect(Collectors.joining(",", "[", "]"));
        wm.getWireMock().register(get(urlPathEqualTo("/user/repos")).withQueryParam("page", equalTo("1"))
                .willReturn(aResponse().withBody(full)));
        wm.getWireMock().register(get(urlPathEqualTo("/user/repos")).withQueryParam("page", equalTo("2"))
                .willReturn(aResponse().withBody("[" + repo("last", false, false, false) + "]")));
        var http = HttpFetcher.builder().maxAttempts(1).build();

        assertThat(new GithubApi(http, wm.getHttpBaseUrl(), "gh-token").ownedRepos()).hasSize(101)
                .extracting(GithubApi.Repo::fullName).contains("you/last");
    }

    @Test
    void rulesetsAcceptRulesetAndClassicProtection(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("ruleset", false, false, false), repo("classic", false, false, false),
                repo("old", false, true, false), repo("fork", false, false, true), repo("free", true, false, false));
        answer(wm, "/repos/you/ruleset/rules/branches/main", 200, "[{\"type\":\"deletion\"},{\"type\":\"pull_request\"}]");
        answer(wm, "/repos/you/classic/rules/branches/main", 200, "[]");
        answer(wm, "/repos/you/classic/branches/main/protection", 200, "{\"required_status_checks\":{\"strict\":true}}");
        answer(wm, "/repos/you/free/rules/branches/main", 403,
                "{\"message\":\"Upgrade to GitHub Pro or make this repository public to enable this feature.\"}");

        var outcome = posture(new RulesetsCheck(source(wm)));

        assertThat(outcome.status()).isEqualTo(Status.PASS);
        assertThat(outcome.message()).contains("2 repositories").contains("1 private");
    }

    @Test
    void unprotectedDefaultBranchIsReported(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("a", false, false, false));
        answer(wm, "/repos/you/a/rules/branches/main", 200, "[{\"type\":\"deletion\"}]");
        answer(wm, "/repos/you/a/branches/main/protection", 404, "{\"message\":\"Branch not protected\"}");

        var outcome = posture(new RulesetsCheck(source(wm)));

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).contains("you/a");
        assertThat(outcome.fixHint()).contains("ruleset");
    }

    @Test
    void repoSecurityListsWhatIsOff(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("good", false, false, false), repo("bad", false, false, false), repo("priv", true, false, false));
        answer(wm, "/repos/you/good", 200, """
                {"security_and_analysis":{"secret_scanning":{"status":"enabled"},
                 "secret_scanning_push_protection":{"status":"enabled"}}}""");
        answer(wm, "/repos/you/bad", 200, """
                {"security_and_analysis":{"secret_scanning":{"status":"enabled"},
                 "secret_scanning_push_protection":{"status":"disabled"}}}""");
        answer(wm, "/repos/you/good/vulnerability-alerts", 204, "");
        answer(wm, "/repos/you/bad/vulnerability-alerts", 404, "{}");
        answer(wm, "/repos/you/priv/vulnerability-alerts", 204, "");

        var outcome = posture(new RepoSecurityCheck(source(wm)));

        assertThat(outcome.status()).isEqualTo(Status.WARN);
        assertThat(outcome.message()).isEqualTo("Security features off: you/bad (push protection, Dependabot alerts)");
    }

    @Test
    void hiddenSecuritySettingsAreAnErrorNotAFinding(WireMockRuntimeInfo wm) {
        repos(wm, repo("a", false, false, false));
        answer(wm, "/repos/you/a", 200, "{\"full_name\":\"you/a\"}");

        assertThatThrownBy(() -> run(new RepoSecurityCheck(source(wm)))).hasMessageContaining("Administration: read");
    }

    @Test
    void onlyGetRequestsAreSent(WireMockRuntimeInfo wm) throws Exception {
        repos(wm, repo("a", false, false, false));
        answer(wm, "/repos/you/a/keys", 200, "[]");

        run(new DeployKeysCheck(source(wm)));

        assertThat(wm.getWireMock().getServeEvents()).isNotEmpty()
                .allSatisfy(e -> assertThat(e.getRequest().getMethod()).isEqualTo(RequestMethod.GET));
    }
}
