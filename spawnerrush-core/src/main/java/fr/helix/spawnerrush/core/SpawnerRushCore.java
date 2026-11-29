package fr.helix.spawnerrush.core;

import org.bukkit.plugin.java.JavaPlugin;

/**
 * Entry point of the SpawnerRush Core plugin.
 * Shared services (database, configuration, integrations) will live here.
 */
public final class SpawnerRushCore extends JavaPlugin {

    @Override
    public void onEnable() {
        getLogger().info("SpawnerRush Core " + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("SpawnerRush Core disabled.");
    }
}
