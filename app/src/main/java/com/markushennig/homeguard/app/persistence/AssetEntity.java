package com.markushennig.homeguard.app.persistence;

import com.markushennig.homeguard.core.check.Area;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Optional;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "asset")
public class AssetEntity extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "asset_key", nullable = false, unique = true)
    public String key;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Area area;

    @Column(nullable = false)
    public String type;

    @Column(nullable = false)
    public String name;

    /** Non-secret attributes of the inventory entry, for the dashboard. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    public String attributes = "{}";

    /** False once the asset is no longer in the inventory; history is kept. */
    @Column(nullable = false)
    public boolean active = true;

    public static Optional<AssetEntity> findByKey(String key) {
        return find("key", key).firstResultOptional();
    }
}
