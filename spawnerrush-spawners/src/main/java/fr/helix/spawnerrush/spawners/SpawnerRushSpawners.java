package fr.helix.spawnerrush.spawners;

import fr.helix.spawnerrush.core.config.ConfigFile;
import fr.helix.spawnerrush.core.database.Database;
import fr.helix.spawnerrush.core.message.Messages;
import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.spawners.api.DefaultAccessPolicy;
import fr.helix.spawnerrush.spawners.api.SpawnerAccessPolicy;
import fr.helix.spawnerrush.spawners.command.AdminCommands;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.listener.BlockListener;
import fr.helix.spawnerrush.spawners.listener.DropListener;
import fr.helix.spawnerrush.spawners.listener.FusionListener;
import fr.helix.spawnerrush.spawners.listener.ItemListener;
import fr.helix.spawnerrush.spawners.listener.StackListener;
import fr.helix.spawnerrush.spawners.menu.Menus;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** SR-Spawners : obtention, production, fusion et vol des spawners ; collecteurs automatiques. */
public final class SpawnerRushSpawners extends JavaPlugin {

    private ConfigFile config;
    private Messages messages;
    private volatile SpawnersSettings settings;
    private EconomyService economy;
    private SpawnerService service;
    private Items items;
    private Tasks tasks;
    private SpawnerAccessPolicy defaultPolicy;

    @Override
    public void onEnable() {
        for (String dependency : new String[] {"SpawnerRush-Core", "SpawnerRush-Economy"}) {
            if (!getServer().getPluginManager().isPluginEnabled(dependency)) {
                getLogger().severe(dependency + " is disabled. Disabling SpawnerRush-Spawners.");
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
        }
        Database database = getServer().getServicesManager().load(Database.class);
        economy = getServer().getServicesManager().load(EconomyService.class);
        if (database == null || economy == null) {
            getLogger().severe("SpawnerRush-Core or SpawnerRush-Economy services are missing. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        config = new ConfigFile(this, "config.yml");
        messages = new Messages(this);
        settings = SpawnersSettings.from(config.get(), getLogger());
        service = new SpawnerService(database, economy, () -> settings, System::currentTimeMillis, getLogger());
        try {
            service.migrate();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Could not create spawner tables. Disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        items = new Items(this, messages, () -> settings, () -> economy);
        tasks = new Tasks(this, service.executor());
        defaultPolicy = new DefaultAccessPolicy(() -> settings);
        getServer().getServicesManager().register(SpawnerAccessPolicy.class, defaultPolicy, this, ServicePriority.Lowest);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new DropListener(this), this);
        pm.registerEvents(new BlockListener(this), this);
        pm.registerEvents(new FusionListener(this), this);
        pm.registerEvents(new ItemListener(this), this);
        pm.registerEvents(new StackListener(this), this);
        pm.registerEvents(new Menus(this), this);

        register("srspawner", new AdminCommands(this, false));
        register("srcollector", new AdminCommands(this, true));

        getLogger().info("SpawnerRush Spawners " + getPluginMeta().getVersion() + " enabled ("
                + settings.mobs().size() + " mob types configured).");
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        // Les opérations en cours se terminent sur l'exécuteur de SR-Core, fermé après ce plugin.
    }

    private void register(String name, AdminCommands executor) {
        PluginCommand command = Objects.requireNonNull(getCommand(name), name + " missing in plugin.yml");
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    /** Recharge config.yml et messages.yml. */
    public void reloadFiles() {
        config.reload();
        messages.reload();
        settings = SpawnersSettings.from(config.get(), getLogger());
    }

    /** config.yml (utilisé par les menus temporaires). */
    @Override
    public org.bukkit.configuration.file.FileConfiguration getConfig() {
        return config.get();
    }

    /** Lâche un objet ; s'il est protégé, seul {@code protectedFor} peut le ramasser pendant le délai configuré. */
    public void drop(Location location, ItemStack stack, UUID protectedFor) {
        Item item = location.getWorld().dropItemNaturally(location, stack);
        int seconds = settings.ownerProtectionSeconds();
        if (protectedFor == null || seconds <= 0) {
            return;
        }
        item.setOwner(protectedFor);
        item.getPersistentDataContainer().set(items.protectUntilKey(), PersistentDataType.LONG,
                System.currentTimeMillis() + seconds * 1000L);
        getServer().getScheduler().runTaskLater(this, () -> {
            if (item.isValid()) {
                item.setOwner(null);
                item.getPersistentDataContainer().remove(items.protectUntilKey());
            }
        }, seconds * 20L);
    }

    /** Donne un objet ; s'il n'y a plus de place, il tombe aux pieds du joueur. */
    public void give(Player player, ItemStack stack) {
        if (!player.isOnline()) {
            // Déconnecté pendant l'opération : l'objet tombe à sa dernière position, indestructible et réservé
            // à ce joueur (personne d'autre, ni mob, ni entonnoir ne peut le prendre). Rien n'est perdu ni dupliqué.
            Location last = player.getLocation();
            getLogger().warning(player.getName() + " left during an operation; item kept for them at " + last.toVector());
            Item item = last.getWorld().dropItem(last, stack);
            item.setOwner(player.getUniqueId());
            item.setInvulnerable(true);
            item.setUnlimitedLifetime(true);
            item.getPersistentDataContainer().set(items.protectUntilKey(), PersistentDataType.LONG, Long.MAX_VALUE);
            return;
        }
        player.getInventory().addItem(stack).values()
                .forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
    }

    /** Politique d'accès active : celle de SR-Factions si elle est enregistrée, sinon celle par défaut. */
    public SpawnerAccessPolicy policy() {
        RegisteredServiceProvider<SpawnerAccessPolicy> provider =
                getServer().getServicesManager().getRegistration(SpawnerAccessPolicy.class);
        return provider == null ? defaultPolicy : provider.getProvider();
    }

    public SpawnersSettings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public SpawnerService service() {
        return service;
    }

    public EconomyService economy() {
        return economy;
    }

    public Items items() {
        return items;
    }

    public Tasks tasks() {
        return tasks;
    }
}
