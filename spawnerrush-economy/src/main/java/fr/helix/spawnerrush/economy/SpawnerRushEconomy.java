package fr.helix.spawnerrush.economy;

import fr.helix.spawnerrush.core.config.ConfigFile;
import fr.helix.spawnerrush.core.database.Database;
import fr.helix.spawnerrush.core.message.Messages;
import fr.helix.spawnerrush.economy.command.BalanceCommand;
import fr.helix.spawnerrush.economy.command.BaltopCommand;
import fr.helix.spawnerrush.economy.command.EcoCommand;
import fr.helix.spawnerrush.economy.command.PayCommand;
import fr.helix.spawnerrush.economy.hook.EconomyExpansion;
import fr.helix.spawnerrush.economy.hook.VaultEconomy;
import java.sql.SQLException;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** SR-Economy : comptes joueurs, soldes MariaDB, /balance /pay /baltop /eco, Vault et PlaceholderAPI. */
public final class SpawnerRushEconomy extends JavaPlugin {

    private ConfigFile config;
    private Messages messages;
    private EconomyService service;
    private Runnable unhookPlaceholders = () -> { };

    @Override
    public void onEnable() {
        // Si SR-Core s'est désactivé (base injoignable), ses classes ne sont plus accessibles : on s'arrête avant d'y toucher.
        if (!getServer().getPluginManager().isPluginEnabled("SpawnerRush-Core")) {
            getLogger().severe("SpawnerRush-Core is disabled (database unavailable?). Disabling SpawnerRush-Economy.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        Database database = getServer().getServicesManager().load(Database.class);
        if (database == null) {
            getLogger().severe("SpawnerRush-Core database is not available. Disabling SpawnerRush-Economy.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        config = new ConfigFile(this, "config.yml");
        messages = new Messages(this);
        service = new EconomyService(database, EconomySettings.from(config.get()), getLogger());
        try {
            service.migrate();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Could not create economy tables. Disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // API publique pour les autres plugins Spawner Rush (dépôts transactionnels traçables).
        getServer().getServicesManager().register(EconomyService.class, service, this, org.bukkit.plugin.ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(new PlayerListener(this, service), this);
        getServer().getOnlinePlayers().forEach(this::loadAsync);

        register("balance", new BalanceCommand(this));
        register("pay", new PayCommand(this));
        register("baltop", new BaltopCommand(this));
        register("eco", new EcoCommand(this));

        if (getServer().getPluginManager().getPlugin("Vault") != null) {
            VaultEconomy.register(this, service);
            getLogger().info("Registered as Vault economy provider.");
        } else {
            getLogger().warning("Vault not found: other plugins won't be able to use this economy.");
        }
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            unhookPlaceholders = EconomyExpansion.hook(this, service);
            getLogger().info("PlaceholderAPI placeholders registered (%sreco_...%).");
        }

        long period = service.settings().baltopRefreshSeconds() * 20L;
        getServer().getScheduler().runTaskTimerAsynchronously(this, service::refreshTop, 20L, period);

        getLogger().info("SpawnerRush Economy " + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        getServer().getScheduler().cancelTasks(this);
        unhookPlaceholders.run();
        getServer().getServicesManager().unregisterAll(this);
        // Les opérations en cours se terminent sur l'exécuteur de SR-Core, fermé après ce plugin.
    }

    private void register(String name, TabExecutor executor) {
        PluginCommand command = Objects.requireNonNull(getCommand(name), name + " missing in plugin.yml");
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    /** Charge le compte d'un joueur connecté hors du thread principal. */
    void loadAsync(Player player) {
        CompletableFuture.runAsync(() -> {
            try {
                service.load(player.getUniqueId(), player.getName());
            } catch (SQLException e) {
                getLogger().log(Level.SEVERE, "Could not load economy account of " + player.getName(), e);
            }
        }, service.executor());
    }

    /** Recharge config.yml et messages.yml. */
    public void reloadFiles() {
        config.reload();
        messages.reload();
        service.settings(EconomySettings.from(config.get()));
    }

    public Messages messages() {
        return messages;
    }

    public EconomyService service() {
        return service;
    }
}
