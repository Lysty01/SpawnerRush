package fr.helix.spawnerrush.spawn;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.core.config.ConfigFile;
import fr.helix.spawnerrush.core.message.Messages;
import fr.helix.spawnerrush.spawn.api.SpawnTeleportGuard;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * SR-Spawn : commande /spawn (délai annulé par un déplacement ou des dégâts) et renvoi au spawn officiel quand
 * la position enregistrée d'un joueur n'est plus valide (monde supprimé ou régénéré, position dangereuse).
 *
 * <p>Multiverse-Core reste responsable de la première connexion (first-spawn-override) et de la réapparition
 * après une mort (respawn-world). Ce plugin ne fait que ce que Multiverse ne propose pas.
 */
public final class SpawnerRushSpawn extends JavaPlugin implements Listener, TabExecutor {

    public static final String USE = "spawnerrush.spawn.use";
    public static final String OTHERS = "spawnerrush.spawn.others";
    public static final String BYPASS_DELAY = "spawnerrush.spawn.bypass-delay";

    private record Pending(BukkitTask task, int x, int y, int z) {
    }

    private ConfigFile config;
    private Messages messages;
    private NamespacedKey lastWorldId;
    private final Map<UUID, Pending> pending = new HashMap<>();

    @Override
    public void onEnable() {
        config = new ConfigFile(this, "config.yml");
        messages = new Messages(this);
        lastWorldId = new NamespacedKey(this, "last_world_uid");
        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand command = Objects.requireNonNull(getCommand("spawn"));
        command.setExecutor(this);
        command.setTabCompleter(this);
        if (spawnWorld() == null) {
            getLogger().warning("Spawn world '" + worldName() + "' is not loaded. Check config.yml (spawn-world).");
        }
        getLogger().info("SpawnerRush Spawn " + getPluginMeta().getVersion() + " enabled (spawn world: " + worldName() + ").");
    }

    @Override
    public void onDisable() {
        pending.values().forEach(p -> p.task().cancel());
        pending.clear();
    }

    // ------------------------------------------------------------------ réglages

    private String worldName() {
        return config.get().getString("spawn-world", "spawn");
    }

    private World spawnWorld() {
        return Bukkit.getWorld(worldName());
    }

    /** Point d'apparition du monde spawn (réglé avec /mvsetspawn), ou null si le monde n'est pas chargé. */
    public Location spawnLocation() {
        World world = spawnWorld();
        return world == null ? null : world.getSpawnLocation();
    }

    private int delaySeconds() {
        return Math.max(0, config.get().getInt("teleport-delay-seconds", 5));
    }

    // ------------------------------------------------------------------ /spawn

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload") && sender.hasPermission(OTHERS)) {
            config.reload();
            messages.reload();
            messages.send(sender, "reloaded");
            return true;
        }
        if (args.length >= 1) {
            if (!sender.hasPermission(OTHERS)) {
                messages.send(sender, "no-permission");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                messages.send(sender, "player-not-found", value("player", args[0]));
                return true;
            }
            if (teleportNow(target, "teleported")) {
                messages.send(sender, "sent-other", value("player", target.getName()));
            } else {
                messages.send(sender, "spawn-unavailable");
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            messages.send(sender, "usage", value("label", label));
            return true;
        }
        if (!player.hasPermission(USE)) {
            messages.send(player, "no-permission");
            return true;
        }
        if (spawnLocation() == null) {
            messages.send(player, "spawn-unavailable");
            return true;
        }
        if (pending.containsKey(player.getUniqueId())) {
            messages.send(player, "already-pending");
            return true;
        }
        String blocked = guardReason(player);
        if (blocked != null) {
            messages.send(player, blocked);
            return true;
        }
        int delay = player.hasPermission(BYPASS_DELAY) ? 0 : delaySeconds();
        if (delay == 0) {
            teleportNow(player, "teleported");
            return true;
        }
        Location at = player.getLocation();
        BukkitTask task = getServer().getScheduler().runTaskLater(this, () -> {
            pending.remove(player.getUniqueId());
            if (!player.isOnline()) {
                return;
            }
            String reason = guardReason(player); // entré en combat pendant le délai ?
            if (reason != null) {
                messages.send(player, reason);
                return;
            }
            teleportNow(player, "teleported");
        }, delay * 20L);
        pending.put(player.getUniqueId(), new Pending(task, at.getBlockX(), at.getBlockY(), at.getBlockZ()));
        messages.send(player, "teleport-pending", value("seconds", delay));
        return true;
    }

    /** Raison du refus donnée par un {@link SpawnTeleportGuard} (futur Combat Tag), ou null. */
    private String guardReason(Player player) {
        for (var registration : getServer().getServicesManager().getRegistrations(SpawnTeleportGuard.class)) {
            String reason = registration.getProvider().denyReason(player);
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    private boolean teleportNow(Player player, String messageKey) {
        Location spawn = spawnLocation();
        if (spawn == null) {
            return false;
        }
        player.teleportAsync(spawn, PlayerTeleportEvent.TeleportCause.COMMAND).thenAccept(ok -> {
            if (ok) {
                messages.send(player, messageKey);
            }
        });
        return true;
    }

    private void cancel(Player player, String reasonKey) {
        Pending p = pending.remove(player.getUniqueId());
        if (p != null) {
            p.task().cancel();
            messages.send(player, reasonKey);
        }
    }

    /**
     * Le spawn est une île au-dessus du vide : un joueur qui tombe sous l'île est ramené au point de spawn
     * avant de mourir, pour ne jamais perdre son inventaire dans le vide.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFallIntoVoid(PlayerMoveEvent event) {
        double y = event.getTo().getY();
        if (y >= config.get().getDouble("void-rescue.below-y", -64) || !config.get().getBoolean("void-rescue.enabled", true)) {
            return;
        }
        World world = event.getTo().getWorld();
        if (world == null || !world.getName().equals(worldName())) {
            return;
        }
        Player player = event.getPlayer();
        player.setFallDistance(0);
        player.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        teleportNow(player, "void-rescued");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Pending p = pending.get(event.getPlayer().getUniqueId());
        if (p != null && config.get().getBoolean("cancel-on-move", true) && Safety.changedBlock(p.x(), p.y(), p.z(),
                event.getTo().getBlockX(), event.getTo().getBlockY(), event.getTo().getBlockZ())) {
            cancel(event.getPlayer(), "cancelled-move");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && pending.containsKey(player.getUniqueId())
                && config.get().getBoolean("cancel-on-damage", true)) {
            cancel(player, "cancelled-damage");
        }
    }

    // ------------------------------------------------------------------ connexion et déconnexion

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Pending p = pending.remove(player.getUniqueId());
        if (p != null) {
            p.task().cancel();
        }
        // Mémorise le monde exact (UID) : s'il est supprimé ou régénéré (nouvelle saison), on le saura à la reconnexion.
        player.getPersistentDataContainer().set(lastWorldId, PersistentDataType.STRING, player.getWorld().getUID().toString());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPlayedBefore() || !config.get().getBoolean("join.fix-invalid-location", true)) {
            return; // première connexion : Multiverse-Core (first-spawn-override) s'en charge
        }
        String reason = invalidReason(player);
        if (reason == null) {
            return;
        }
        // Un tick plus tard : le joueur est entièrement chargé.
        getServer().getScheduler().runTask(this, () -> {
            if (player.isOnline() && teleportNow(player, "relocated")) {
                getLogger().info("Sent " + player.getName() + " to spawn on join (" + reason + ").");
            }
        });
    }

    /** Raison pour laquelle la position du joueur n'est plus valide, ou null si elle l'est. */
    private String invalidReason(Player player) {
        String saved = player.getPersistentDataContainer().get(lastWorldId, PersistentDataType.STRING);
        if (saved != null && !saved.equals(player.getWorld().getUID().toString())
                && Bukkit.getWorld(UUID.fromString(saved)) == null) {
            return "world removed or regenerated";
        }
        if (!Safety.isSafe(player.getLocation())) {
            return "unsafe location";
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(OTHERS)) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
        }
        return List.of();
    }
}
