package com.markushennig.homeguard.app.persistence;

import com.markushennig.homeguard.core.check.Asset;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.plan.AssetCatalog;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jboss.logging.Logger;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mirrors the inventory's assets into the database on startup. Assets removed from the inventory are marked inactive;
 * their history stays. Attributes contain secret references at most, never secret values.
 */
@ApplicationScoped
public class AssetSync {

    private static final Logger LOG = Logger.getLogger(AssetSync.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Inject
    Inventory inventory;

    void onStart(@Observes @Priority(100) StartupEvent event) {
        sync(AssetCatalog.from(inventory));
    }

    @Transactional
    public void sync(List<Asset> assets) {
        Set<String> keys = new HashSet<>();
        for (Asset asset : assets) {
            keys.add(asset.key());
            AssetEntity entity = AssetEntity.findByKey(asset.key()).orElseGet(AssetEntity::new);
            entity.key = asset.key();
            entity.area = asset.area();
            entity.type = asset.type();
            entity.name = asset.name();
            entity.attributes = asset.source() == null ? "{}" : JSON.writeValueAsString(asset.source());
            entity.active = true;
            entity.persist();
        }
        long deactivated = AssetEntity.update("active = false where key not in ?1 and active = true",
                keys.isEmpty() ? Set.of("") : keys);
        LOG.infof("Assets synchronized: %d active, %d deactivated", assets.size(), deactivated);
    }

    @Transactional
    public AssetEntity require(String key) {
        return AssetEntity.findByKey(key).orElseThrow(() -> new IllegalStateException("unknown asset " + key));
    }
}
