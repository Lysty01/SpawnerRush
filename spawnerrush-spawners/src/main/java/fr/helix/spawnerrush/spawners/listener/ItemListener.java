package fr.helix.spawnerrush.spawners.listener;

import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import java.util.UUID;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * Spawners et collecteurs au sol : indestructibles et sans disparition (configurable),
 * et réservés au joueur responsable pendant la protection (ni autre joueur, ni mob, ni entonnoir).
 */
public final class ItemListener implements Listener {

    private final SpawnerRushSpawners plugin;

    public ItemListener(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item item = event.getEntity();
        if (plugin.settings().protectDroppedItems() && plugin.items().isOurs(item.getItemStack())) {
            item.setInvulnerable(true);
            item.setUnlimitedLifetime(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDespawn(ItemDespawnEvent event) {
        if (plugin.settings().protectDroppedItems() && plugin.items().isOurs(event.getEntity().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPickup(EntityPickupItemEvent event) {
        Item item = event.getItem();
        if (!isProtected(item)) {
            return;
        }
        UUID owner = item.getOwner();
        if (!(event.getEntity() instanceof Player player) || owner == null || !owner.equals(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (isProtected(event.getItem())) {
            event.setCancelled(true);
        }
    }

    private boolean isProtected(Item item) {
        Long until = item.getPersistentDataContainer().get(plugin.items().protectUntilKey(), PersistentDataType.LONG);
        return until != null && until > System.currentTimeMillis();
    }
}
