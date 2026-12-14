package com.markushennig.homeguard.app.persistence;

import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.finding.FindingStatus;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "finding")
public class FindingEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "check_id", nullable = false)
    public String checkId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id")
    public AssetEntity asset;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Severity severity;

    @Column(nullable = false)
    public String title;

    /** Structured details, e.g. the JSON diff. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    public String details = "{}";

    @Column(name = "fix_hint")
    public String fixHint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public FindingStatus status;

    /** For DETECT findings: hash of the snapshot that raised or last updated it. */
    @Column(name = "snapshot_hash")
    public String snapshotHash;

    @Column(name = "first_seen", nullable = false)
    public Instant firstSeen;

    @Column(name = "last_seen", nullable = false)
    public Instant lastSeen;

    @Column(name = "notified_at")
    public Instant notifiedAt;

    @Column(name = "resolved_at")
    public Instant resolvedAt;

    /** The finding with its asset loaded, for use outside the transaction; null if unknown. */
    public static FindingEntity findWithAsset(long id) {
        return FindingEntity.<FindingEntity>find("from FindingEntity f join fetch f.asset where f.id = ?1", id)
                .firstResult();
    }

    public static Optional<FindingEntity> findActive(String checkId, AssetEntity asset) {
        return find("checkId = ?1 and asset = ?2 and status in ?3", checkId, asset,
                List.of(FindingStatus.OPEN, FindingStatus.ACKNOWLEDGED)).firstResultOptional();
    }
}
