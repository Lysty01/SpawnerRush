package fr.helix.spawnerrush.core;

import fr.helix.spawnerrush.core.command.CoreCommand;
import fr.helix.spawnerrush.core.config.ConfigFile;
import fr.helix.spawnerrush.core.database.Database;
import fr.helix.spawnerrush.core.database.DatabaseSettings;
import fr.helix.spawnerrush.core.database.HikariDatabase;
import fr.helix.spawnerrush.core.message.Messages;
import java.util.Objects;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * SR-Core : socle commun des plugins Spawner Rush.
 * Ouvre le pool MariaDB partagé et le publie comme service {@link Database}. Aucun gameplay.
 */
public final class SpawnerRushCore extends JavaPlugin {

    private ConfigFile config;
    private Messages messages;
    private HikariDatabase database;

    @Override
    public void onEnable() {
        config = new ConfigFile(this, "config.yml");
        messages = new Messages(this);

        try {
            DatabaseSettings settings = DatabaseSettings.from(config.get().getConfigurationSection("database"));
            database = new HikariDatabase(settings, getLogger());
            getLogger().info("Connected to MariaDB at " + settings.host() + ":" + settings.port()
                    + "/" + settings.name() + " (pool size " + settings.maximumPoolSize() + ").");
        } catch (RuntimeException e) {
            getLogger().severe("Could not connect to MariaDB: " + e.getMessage());
            getLogger().severe("Check the 'database' section of plugins/SpawnerRush-Core/config.yml. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getServicesManager().register(Database.class, database, this, ServicePriority.Normal);

        PluginCommand command = Objects.requireNonNull(getCommand("srcore"), "srcore command missing in plugin.yml");
        CoreCommand executor = new CoreCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getLogger().info("SpawnerRush Core " + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        if (database != null) {
            database.close();
            database = null;
            getLogger().info("Database pool closed.");
        }
    }

    /** Recharge config.yml et messages.yml. Les paramètres de base de données exigent un redémarrage. */
    public void reloadFiles() {
        config.reload();
        messages.reload();
    }

    public Messages messages() {
        return messages;
    }

    public HikariDatabase database() {
        return database;
    }
}
