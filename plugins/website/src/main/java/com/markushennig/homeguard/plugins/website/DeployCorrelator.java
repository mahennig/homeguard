package com.markushennig.homeguard.plugins.website;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.check.Check;
import com.markushennig.homeguard.core.check.CheckContext;
import com.markushennig.homeguard.core.diff.Change;
import com.markushennig.homeguard.core.finding.Correlator;
import com.markushennig.homeguard.core.http.HttpFetcher;
import com.markushennig.homeguard.core.inventory.Inventory;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code web.deploy-correlation}: a {@code web.content} change counts as EXPECTED when a deploy workflow of the
 * website's {@code repo} completed successfully within {@code deploy_window_minutes} (default 30) before detection.
 * Reads workflow runs through the GitHub API (read-only); uses {@code accounts.github.token} if configured.
 */
@Singleton
public class DeployCorrelator implements Correlator {

    /** Workflow name GitHub uses for the built-in Pages deployment. */
    static final String PAGES_WORKFLOW = "pages build and deployment";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Sources sources;

    @Inject
    public DeployCorrelator(Sources sources) {
        this.sources = sources;
    }

    @Override
    public Optional<String> correlate(Check check, Asset asset, List<Change> changes, Instant detectedAt,
            CheckContext ctx) throws IOException, InterruptedException {
        if (!"web.content".equals(check.id()) || !asset.is(Inventory.Website.class)) {
            return Optional.empty();
        }
        Inventory.Website site = asset.source(Inventory.Website.class);
        if (site.repo() == null || "manual".equals(site.deploy())) {
            return Optional.empty();
        }
        List<String> workflows = site.deployWorkflows().isEmpty() && "github-pages".equals(site.hosting())
                ? List.of(PAGES_WORKFLOW) : site.deployWorkflows();
        if (workflows.isEmpty()) {
            return Optional.empty();
        }
        Duration window = Duration.ofMinutes(ctx.settings().intParam("deploy_window_minutes", 30));
        Instant from = detectedAt.minus(window);

        HttpFetcher.Request request = HttpFetcher.Request.get(URI.create(sources.github() + "/repos/" + site.repo()
                        + "/actions/runs?status=success&per_page=50&created=%3E%3D"
                        + from.minus(Duration.ofHours(2)).truncatedTo(ChronoUnit.SECONDS)))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28");
        var github = ctx.inventory() == null ? null : ctx.inventory().accounts().github();
        if (github != null && github.token() != null) {
            request = request.header("Authorization", "Bearer " + ctx.secrets().resolve(github.token()));
        }
        HttpFetcher.Response response = ctx.http().send(request);
        if (!response.ok()) {
            throw new IOException("GitHub answered HTTP " + response.status() + " for workflow runs of " + site.repo());
        }

        for (JsonNode run : JSON.readTree(response.body()).path("workflow_runs")) {
            String name = run.path("name").asString();
            boolean matches = workflows.stream().anyMatch(w -> w.equalsIgnoreCase(name)
                    || run.path("path").asString().toLowerCase(Locale.ROOT).endsWith("/" + w.toLowerCase(Locale.ROOT) + ".yml"));
            if (!matches || !"success".equals(run.path("conclusion").asString())) {
                continue;
            }
            Instant completed = Instant.parse(run.path("updated_at").asString());
            if (!completed.isBefore(from) && !completed.isAfter(detectedAt)) {
                return Optional.of("deploy workflow '" + name + "' run #" + run.path("run_number").asLong()
                        + " in " + site.repo() + " succeeded at " + completed);
            }
        }
        return Optional.empty();
    }
}
