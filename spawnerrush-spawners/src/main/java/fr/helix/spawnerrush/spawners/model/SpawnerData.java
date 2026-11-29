package fr.helix.spawnerrush.spawners.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un spawner tel qu'enregistré en base.
 *
 * @param stored     argent stocké dans le spawner à {@code lastUpdate} (toujours 0 s'il est relié à un collecteur)
 * @param lastUpdate horodatage (ms) du dernier calcul de production
 * @param pos        emplacement si posé, sinon null
 */
public record SpawnerData(
        UUID id,
        String mobType,
        Rarity rarity,
        int level,
        UUID owner,
        String ownerName,
        ObjectState state,
        BlockPos pos,
        BigDecimal stored,
        long lastUpdate,
        UUID collectorId) {

    public boolean placed() {
        return state == ObjectState.PLACED;
    }

    public boolean linked() {
        return collectorId != null;
    }
}
