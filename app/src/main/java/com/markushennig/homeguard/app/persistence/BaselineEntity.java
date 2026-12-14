package com.markushennig.homeguard.app.persistence;

import com.markushennig.homeguard.core.finding.AcceptedBy;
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
import java.util.Optional;

@Entity
@Table(name = "baseline")
public class BaselineEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "check_id", nullable = false)
    public String checkId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id")
    public AssetEntity asset;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id")
    public SnapshotEntity snapshot;

    @Column(name = "accepted_at", nullable = false)
    public Instant acceptedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "accepted_by", nullable = false)
    public AcceptedBy acceptedBy;

    public static Optional<BaselineEntity> findFor(String checkId, AssetEntity asset) {
        return find("checkId = ?1 and asset = ?2", checkId, asset).firstResultOptional();
    }
}
