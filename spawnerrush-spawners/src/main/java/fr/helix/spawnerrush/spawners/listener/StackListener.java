package fr.helix.spawnerrush.spawners.listener;

import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.model.ObjectState;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Remet à jour les spawners de l'inventaire d'un joueur à la connexion et à chaque fermeture d'inventaire :
 * <ul>
 *   <li>anciens objets (un identifiant par objet, d'avant l'empilement) : s'ils sont vides, ils deviennent des objets
 *       empilables (la base les passe à l'état STACKED) ; s'ils contiennent de l'argent, ils restent uniques.
 *       Aucun spawner ni argent n'est perdu : un objet que la base ne reconnaît pas est rendu tel quel ;</li>
 *   <li>objets empilables dont le texte a changé (valeurs de production, messages) : remplacés par la version actuelle
 *       pour qu'ils continuent de s'empiler avec les nouveaux.</li>
 * </ul>
 */
public final class StackListener implements Listener {

    private final SpawnerRushSpawners plugin;
    /** Joueurs dont une conversion est en cours (thread principal uniquement). */
    private final Set<UUID> converting = new HashSet<>();

    public StackListener(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                normalize(player);
            }
        }, 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            // Le tick suivant : l'inventaire est alors dans son état final (grille de craft rendue, etc.).
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    normalize(player);
                }
            });
        }
    }

    private record Legacy(int slot, ItemStack item, UUID id) {
    }

    public void normalize(Player player) {
        UUID playerId = player.getUniqueId();
        if (converting.contains(playerId)) {
            return;
        }
        PlayerInventory inventory = player.getInventory();
        List<Legacy> legacy = new ArrayList<>();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null) {
                continue;
            }
            ItemStack refreshed = plugin.items().refreshed(item);
            if (refreshed != null) {
                inventory.setItem(slot, refreshed);
                continue;
            }
            if (item.getAmount() == 1 && plugin.items().isLegacySpawner(item)) {
                UUID id = plugin.items().spawnerId(item).orElseThrow();
                if (plugin.tasks().acquire(id)) {
                    legacy.add(new Legacy(slot, item.clone(), id));
                }
            }
        }
        if (legacy.isEmpty()) {
            return;
        }
        // Les anciens objets quittent l'inventaire pendant la conversion (quelques millisecondes),
        // pour qu'ils ne puissent pas être utilisés ou déplacés en même temps.
        legacy.forEach(l -> inventory.setItem(l.slot(), null));
        converting.add(playerId);
        List<UUID> ids = legacy.stream().map(Legacy::id).toList();
        plugin.tasks().run(() -> plugin.service().stackLegacy(ids, player.getName()), states -> {
            finish(playerId, ids);
            int converted = 0;
            for (Legacy l : legacy) {
                SpawnerData s = states.get(l.id());
                ItemStack back;
                if (s != null && s.state() == ObjectState.STACKED) {
                    back = plugin.items().spawnerItem(s); // objet empilable
                    converted++;
                } else if (s != null && s.state() == ObjectState.ITEM) {
                    back = plugin.items().uniqueItem(s); // contient de l'argent : reste unique
                } else {
                    back = l.item(); // inconnu ou déjà utilisé : rendu tel quel, il sera refusé à l'usage
                }
                putBack(player, l.slot(), back);
            }
            if (converted > 0) {
                plugin.getLogger().info("Converted " + converted + " old spawner item(s) of " + player.getName()
                        + " to stackable items.");
            }
        }, error -> {
            finish(playerId, ids);
            legacy.forEach(l -> putBack(player, l.slot(), l.item()));
        });
    }

    private void finish(UUID playerId, List<UUID> ids) {
        converting.remove(playerId);
        ids.forEach(plugin.tasks()::release);
    }

    /** Remet l'objet à sa place si elle est libre, sinon ailleurs dans l'inventaire (ou au sol, réservé au joueur). */
    private void putBack(Player player, int slot, ItemStack item) {
        if (player.isOnline() && player.getInventory().getItem(slot) == null) {
            player.getInventory().setItem(slot, item);
        } else {
            plugin.give(player, item);
        }
    }
}
