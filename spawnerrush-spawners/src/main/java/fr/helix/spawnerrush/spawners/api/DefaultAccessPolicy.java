package fr.helix.spawnerrush.spawners.api;

import fr.helix.spawnerrush.spawners.Permissions;
import fr.helix.spawnerrush.spawners.SpawnersSettings;
import fr.helix.spawnerrush.spawners.model.BlockPos;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/** Règles par défaut, en attendant SR-Factions : propriétaire (ou tout le monde selon config.yml), vol autorisé. */
public final class DefaultAccessPolicy implements SpawnerAccessPolicy {

    private final Supplier<SpawnersSettings> settings;

    public DefaultAccessPolicy(Supplier<SpawnersSettings> settings) {
        this.settings = settings;
    }

    @Override
    public boolean mayClaim(Player player, UUID owner, boolean collector) {
        return settings.get().claimAccess() == SpawnersSettings.ClaimAccess.ANYONE
                || player.getUniqueId().equals(owner)
                || player.hasPermission(Permissions.BYPASS_ACCESS);
    }

    @Override
    public boolean mayBreak(Player player, UUID owner, BlockPos pos, boolean collector) {
        return true;
    }

    @Override
    public boolean mayPlace(Player player, BlockPos pos, boolean collector) {
        return true;
    }
}
