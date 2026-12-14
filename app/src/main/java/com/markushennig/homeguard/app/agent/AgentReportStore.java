package com.markushennig.homeguard.app.agent;

import com.markushennig.homeguard.app.persistence.AgentDeviceEntity;
import com.markushennig.homeguard.core.agent.AgentReport;
import com.markushennig.homeguard.core.agent.AgentReports;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Keeps the latest report of every PC agent in the database. */
@ApplicationScoped
public class AgentReportStore implements AgentReports {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Inject
    Clock clock;

    @Transactional
    public void save(String device, String tokenHash, JsonNode report) {
        AgentDeviceEntity entity = AgentDeviceEntity.findByName(device).orElseGet(AgentDeviceEntity::new);
        entity.name = device;
        entity.tokenHash = tokenHash;
        entity.lastReportAt = clock.instant();
        entity.lastReport = JSON.writeValueAsString(report);
        entity.persist();
    }

    /** Called by checks on their own threads, outside any transaction. */
    @Override
    public Optional<AgentReport> latest(String device) {
        return QuarkusTransaction.requiringNew().call(() -> AgentDeviceEntity.findByName(device))
                .filter(d -> d.lastReport != null)
                .map(d -> new AgentReport(device, d.lastReportAt, JSON.readTree(d.lastReport)));
    }
}
