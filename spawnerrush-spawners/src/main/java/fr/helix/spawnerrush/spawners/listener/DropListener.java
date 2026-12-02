package fr.helix.spawnerrush.spawners.listener;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.spawners.Production;
import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.SpawnersSettings;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;

/**
 * Drop d'un spawner quand un joueur tue un mob apparu naturellement : exactement un spawner du type du mob,
 * à chaque kill éligible (100 %, sans bonus Looting). Les mobs générés artificiellement restent exclus.
 */
public final class DropListener implements Listener {

    private final SpawnerRushSpawners plugin;

    public DropListener(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (killer == null) {
            return;
        }
        SpawnersSettings settings = plugin.settings();
        if (killer.getGameMode() == GameMode.CREATIVE && !settings.allowCreativeKills()) {
            return;
        }
        String mob = entity.getType().name();
        if (!Production.eligible(settings, mob, entity.getEntitySpawnReason().name())) {
            return;
        }
        Rarity rarity = settings.mob(mob).rarity();
        Location location = entity.getLocation();
        UUID killerId = killer.getUniqueId();
        String killerName = killer.getName();
        plugin.tasks().run(
                () -> plugin.service().createSpawner(mob, rarity, 1, killerId, killerName, killerName,
                        "DROP " + entity.getEntitySpawnReason()),
                result -> {
                    if (result.status() != SpawnerService.Status.SUCCESS) {
                        plugin.messages().send(killer, "error");
                        return;
                    }
                    plugin.drop(location, plugin.items().spawnerItem(result.spawner()), killerId);
                    plugin.messages().send(killer, "spawner-dropped", value("mob", Items.mobName(mob)),
                            value("rarity", rarity.displayName()));
                },
                error -> plugin.messages().send(killer, "error"));
    }
}
