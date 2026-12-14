package com.markushennig.homeguard.app.persistence;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A PC agent with its latest report. Only the SHA-256 hash of its device token is stored. */
@Entity
@Table(name = "agent_device")
public class AgentDeviceEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true)
    public String name;

    @Column(name = "token_hash", nullable = false)
    public String tokenHash;

    @Column(name = "last_report_at")
    public Instant lastReportAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "last_report")
    public String lastReport;

    public static Optional<AgentDeviceEntity> findByName(String name) {
        return find("name", name).firstResultOptional();
    }
}
