package com.markushennig.homeguard.app.agent;

import com.markushennig.homeguard.core.diff.Hashing;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretMissingException;
import com.markushennig.homeguard.core.secret.SecretResolver;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;
import org.jboss.logging.Logger;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives the reports of the PC agents. The device is identified by its token before the body is parsed; the hub
 * only knows the token's SHA-256 hash. Log lines never contain the token or report contents.
 */
@Path("/api/agent/report")
public class AgentReportResource {

    private static final Logger LOG = Logger.getLogger(AgentReportResource.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String BEARER = "Bearer ";

    private record Device(String name, String tokenHash) {
    }

    @Inject
    Inventory inventory;
    @Inject
    SecretResolver secrets;
    @Inject
    AgentReportStore store;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response report(@HeaderParam("Authorization") String authorization, String body) {
        Optional<Device> device = authenticate(authorization);
        if (device.isEmpty()) {
            LOG.warn("Agent report rejected: unknown device token");
            return Response.status(Response.Status.UNAUTHORIZED).header("WWW-Authenticate", "Bearer").build();
        }
        String name = device.get().name();
        JsonNode report;
        try {
            report = JSON.readTree(body);
        } catch (JacksonException e) {
            LOG.warnf("Agent report from %s rejected: not valid JSON", name);
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
        if (!report.path("results").isObject() || !report.path("device").isString()
                || !name.equals(report.path("device").asString())) {
            LOG.warnf("Agent report from %s rejected: no results, or sent for another device name", name);
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
        store.save(name, device.get().tokenHash(), report);
        LOG.infof("Agent report from %s: %d queries, %d failed", name, report.path("results").size(),
                report.path("errors").size());
        return Response.noContent().build();
    }

    private Optional<Device> authenticate(String authorization) {
        if (!inventory.pluginEnabled("windows-agent") || authorization == null || !authorization.startsWith(BEARER)) {
            return Optional.empty();
        }
        String hash = Hashing.sha256(authorization.substring(BEARER.length()).trim());
        Device match = null;
        for (Inventory.Pc pc : inventory.pcs()) {
            try {
                String expected = secrets.resolve(pc.agentTokenHash()).trim().toLowerCase(Locale.ROOT);
                if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), hash.getBytes(StandardCharsets.UTF_8))) {
                    match = new Device(pc.name(), hash);
                }
            } catch (SecretMissingException e) {
                LOG.warnf("No agent token hash configured for %s: %s", pc.name(), e.getMessage());
            }
        }
        return Optional.ofNullable(match);
    }
}
