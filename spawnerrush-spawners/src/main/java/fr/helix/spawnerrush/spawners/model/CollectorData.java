package fr.helix.spawnerrush.spawners.model;

import java.math.BigDecimal;
import java.util.UUID;

/** Un collecteur tel qu'enregistré en base. {@code stored} n'inclut pas la production non encore réglée des spawners reliés. */
public record CollectorData(
        UUID id,
        UUID owner,
        String ownerName,
        ObjectState state,
        BlockPos pos,
        BigDecimal stored) {

    public boolean placed() {
        return state == ObjectState.PLACED;
    }
}
