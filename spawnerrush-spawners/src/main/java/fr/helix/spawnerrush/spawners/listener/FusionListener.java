package fr.helix.spawnerrush.spawners.listener;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.spawners.FusionPlan;
import fr.helix.spawnerrush.spawners.Permissions;
import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.model.SpawnerKind;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import fr.helix.spawnerrush.spawners.storage.SpawnerService.MergeInput;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

/**
 * Fusion de deux spawners identiques dans une grille de craft (table de craft ou grille 2×2 de l'inventaire).
 *
 * <p>L'objet affiché en résultat est un simple aperçu, sans identifiant. Au clic sur le résultat (normal, shift,
 * touche numérique, touche Q, double clic…), le clic est annulé et exactement deux spawners sont retirés de la grille
 * tout de suite. La base vérifie et consomme ces deux spawners dans une transaction ; le nouveau spawner n'est donné
 * qu'après le commit. Une seule fusion à la fois par joueur. En cas de refus ou d'erreur, seuls les spawners encore
 * valides en base sont rendus.
 */
public final class FusionListener implements Listener {

    private final SpawnerRushSpawners plugin;
    /** Joueurs dont une fusion est en cours (thread principal uniquement). */
    private final Set<UUID> fusing = new HashSet<>();

    public FusionListener(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    private static boolean isGrid(CraftingInventory inventory) {
        return inventory.getType() == InventoryType.WORKBENCH || inventory.getType() == InventoryType.CRAFTING;
    }

    /** Plan de fusion pour la grille actuelle, ou null. */
    private FusionPlan plan(ItemStack[] matrix) {
        Items items = plugin.items();
        List<FusionPlan.Cell> cells = new ArrayList<>();
        for (int slot = 0; slot < matrix.length; slot++) {
            ItemStack item = matrix[slot];
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }
            Optional<SpawnerKind> stack = items.stackKind(item);
            Optional<UUID> id = items.spawnerId(item);
            if (stack.isPresent()) {
                cells.add(FusionPlan.Cell.stack(slot, item.getAmount(), stack.get()));
            } else if (id.isPresent() && items.spawnerMob(item).isPresent()) {
                cells.add(FusionPlan.Cell.unique(slot, item.getAmount(), id.get(), items.spawnerMob(item).get(),
                        items.spawnerRarity(item), items.spawnerLevel(item)));
            } else {
                cells.add(FusionPlan.Cell.other(slot, item.getAmount()));
            }
        }
        return FusionPlan.of(cells);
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
        FusionPlan plan = isGrid(inventory) ? plan(matrix) : null;
        // Nos objets ne servent à aucune autre recette.
        inventory.setResult(plan == null ? null
                : plugin.items().fusionPreview(plan.mob(), plan.rarity(), plan.resultLevel()));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory() instanceof CraftingInventory && plugin.items().isFusionPreview(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory() instanceof CraftingInventory inventory)) {
            return;
        }
        if (plugin.items().isFusionPreview(event.getCursor())) {
            event.setCancelled(true); // l'aperçu ne doit jamais circuler (filet de sécurité)
            return;
        }
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR && plugin.items().isFusionPreview(event.getCurrentItem())) {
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
        UUID playerId = player.getUniqueId();
        if (fusing.contains(playerId)) {
            return; // une fusion est déjà en cours : clics répétés ignorés
        }
        FusionPlan plan = isGrid(inventory) ? plan(inventory.getMatrix()) : null;
        if (plan == null) {
            inventory.setResult(null);
            return;
        }
        List<UUID> ids = plan.inputs().stream().map(MergeInput::id).filter(id -> id != null).toList();
        List<UUID> acquired = new ArrayList<>();
        for (UUID id : ids) {
            if (!plugin.tasks().acquire(id)) {
                acquired.forEach(plugin.tasks()::release);
                return;
            }
            acquired.add(id);
        }
        fusing.add(playerId);

        // Consommation immédiate et exacte : deux spawners quittent la grille avant toute réponse de la base.
        ItemStack[] matrix = inventory.getMatrix();
        List<ItemStack> taken = new ArrayList<>();
        for (FusionPlan.Take take : plan.takes()) {
            ItemStack item = matrix[take.slot()];
            ItemStack part = item.clone();
            part.setAmount(take.amount());
            taken.add(part);
            int left = item.getAmount() - take.amount();
            if (left <= 0) {
                matrix[take.slot()] = null;
            } else {
                item.setAmount(left);
            }
        }
        inventory.setMatrix(matrix);
        plugin.getServer().getScheduler().runTask(plugin, player::updateInventory);

        String name = player.getName();
        Runnable done = () -> {
            fusing.remove(playerId);
            acquired.forEach(plugin.tasks()::release);
        };
        plugin.tasks().run(() -> plugin.service().merge(plan.inputs(), playerId, name), result -> {
            done.run();
            switch (result.status()) {
                case SUCCESS -> {
                    SpawnerData s = result.result();
                    plugin.give(player, plugin.items().spawnerItem(s));
                    plugin.messages().send(player, "fusion-success", value("mob", Items.mobName(s.mobType())),
                            value("level", s.level()), value("stored", plugin.items().money(s.stored())));
                }
                case ERROR -> {
                    taken.forEach(item -> plugin.give(player, item)); // rien n'a changé en base
                    plugin.messages().send(player, "error");
                }
                default -> {
                    // Seuls les spawners encore valides en base sont rendus ; les copies sont confisquées.
                    result.returnable().forEach(s -> plugin.give(player, plugin.items().spawnerItem(s)));
                    plugin.messages().send(player, result.status() == SpawnerService.Status.MISMATCH
                            ? "fusion-mismatch" : "fusion-invalid");
                    if (result.returnable().size() < 2) {
                        plugin.getLogger().warning(name + " tried to merge invalid spawner items " + plan.inputs()
                                + " (" + result.status() + "). " + (2 - result.returnable().size()) + " item(s) confiscated.");
                    }
                }
            }
        }, error -> {
            done.run();
            taken.forEach(item -> plugin.give(player, item));
            plugin.messages().send(player, "error");
        });
    }
}
