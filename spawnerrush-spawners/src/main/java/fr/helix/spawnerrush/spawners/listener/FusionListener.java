package fr.helix.spawnerrush.spawners.listener;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.spawners.Permissions;
import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.SpawnersSettings;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

/**
 * Fusion de deux spawners dans une table de craft.
 *
 * <p>L'objet affiché en résultat est un simple aperçu sans identifiant. Au clic (normal, shift, touche numérique,
 * touche Q…), le clic est annulé, les deux spawners sont retirés de la grille immédiatement, puis la base vérifie
 * et consomme leurs identifiants dans une transaction. Le nouveau spawner n'est donné qu'après le commit.
 */
public final class FusionListener implements Listener {

    private final SpawnerRushSpawners plugin;

    public FusionListener(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    private record Pair(UUID first, UUID second, ItemStack firstItem, ItemStack secondItem, String mob, int level) {
    }

    /** Deux spawners seuls dans la grille, même type, même niveau, identifiants différents, un exemplaire chacun. */
    private Pair pair(ItemStack[] matrix) {
        Items items = plugin.items();
        List<ItemStack> present = new ArrayList<>();
        for (ItemStack item : matrix) {
            if (item != null && item.getType() != Material.AIR) {
                present.add(item);
            }
        }
        if (present.size() != 2 || present.stream().anyMatch(i -> i.getAmount() != 1)) {
            return null;
        }
        ItemStack a = present.get(0);
        ItemStack b = present.get(1);
        UUID idA = items.spawnerId(a).orElse(null);
        UUID idB = items.spawnerId(b).orElse(null);
        String mob = items.spawnerMob(a).orElse(null);
        int level = items.spawnerLevel(a);
        if (idA == null || idB == null || idA.equals(idB) || mob == null
                || !mob.equals(items.spawnerMob(b).orElse(null)) || level != items.spawnerLevel(b) || level < 1) {
            return null;
        }
        return new Pair(idA, idB, a.clone(), b.clone(), mob, level);
    }

    private boolean containsOurs(ItemStack[] matrix) {
        for (ItemStack item : matrix) {
            if (plugin.items().isOurs(item)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent event) {
        CraftingInventory inventory = event.getInventory();
        ItemStack[] matrix = inventory.getMatrix();
        if (!containsOurs(matrix)) {
            return;
        }
        Pair pair = inventory.getType() == InventoryType.WORKBENCH ? pair(matrix) : null;
        SpawnersSettings settings = plugin.settings();
        if (pair == null || pair.level() + 1 > settings.maxLevel()) {
            inventory.setResult(null); // nos objets ne servent à aucune autre recette
            return;
        }
        SpawnersSettings.MobSettings mob = settings.mob(pair.mob());
        Rarity rarity = mob == null ? Rarity.COMMON : mob.rarity();
        inventory.setResult(plugin.items().fusionPreview(pair.mob(), rarity, pair.level() + 1));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory() instanceof CraftingInventory inventory)) {
            return;
        }
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR && plugin.items().isFusionPreview(event.getCursor())) {
            event.setCancelled(true);
            return;
        }
        if (event.getSlotType() != InventoryType.SlotType.RESULT || !plugin.items().isFusionPreview(event.getCurrentItem())) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.hasPermission(Permissions.SPAWNER_FUSION)) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        Pair pair = inventory.getType() == InventoryType.WORKBENCH ? pair(inventory.getMatrix()) : null;
        if (pair == null) {
            inventory.setResult(null);
            return;
        }
        if (!plugin.tasks().acquire(pair.first())) {
            return;
        }
        if (!plugin.tasks().acquire(pair.second())) {
            plugin.tasks().release(pair.first());
            return;
        }
        // Consommation immédiate : la grille est vidée avant toute réponse de la base.
        inventory.setMatrix(new ItemStack[inventory.getMatrix().length]);
        inventory.setResult(null);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);

        UUID playerId = player.getUniqueId();
        String name = player.getName();
        plugin.tasks().run(() -> plugin.service().merge(pair.first(), pair.second(), playerId, name), result -> {
            plugin.tasks().release(pair.first());
            plugin.tasks().release(pair.second());
            switch (result.status()) {
                case SUCCESS -> {
                    SpawnerData s = result.result();
                    plugin.give(player, plugin.items().spawnerItem(s));
                    plugin.messages().send(player, "fusion-success", value("mob", Items.mobName(s.mobType())),
                            value("level", s.level()), value("stored", plugin.items().money(s.stored())));
                }
                case ERROR -> {
                    plugin.give(player, pair.firstItem());
                    plugin.give(player, pair.secondItem());
                    plugin.messages().send(player, "error");
                }
                default -> {
                    // Seuls les spawners encore valides en base sont rendus ; les copies sont confisquées.
                    result.returnable().forEach(s -> plugin.give(player, plugin.items().spawnerItem(s)));
                    plugin.messages().send(player, result.status() == SpawnerService.Status.MISMATCH
                            ? "fusion-mismatch" : "fusion-invalid");
                    if (result.returnable().size() < 2) {
                        plugin.getLogger().warning(name + " tried to merge invalid spawner items " + pair.first()
                                + " / " + pair.second() + " (" + result.status() + ").");
                    }
                }
            }
        }, error -> {
            plugin.tasks().release(pair.first());
            plugin.tasks().release(pair.second());
            plugin.give(player, pair.firstItem());
            plugin.give(player, pair.secondItem());
            plugin.messages().send(player, "error");
        });
    }
}
