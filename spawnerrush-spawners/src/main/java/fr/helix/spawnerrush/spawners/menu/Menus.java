package fr.helix.spawnerrush.spawners.menu;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.spawners.Permissions;
import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.model.BlockPos;
import fr.helix.spawnerrush.spawners.model.CollectorData;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Menus FONCTIONNELS TEMPORAIRES du spawner et du collecteur, pour tester les mécaniques.
 * Ce n'est pas l'interface finale : la disposition, les textures et l'apparence viendront des maquettes de la
 * direction artistique. Taille et emplacements sont lus dans config.yml (menus.*) pour pouvoir suivre ces maquettes,
 * et chaque élément est un ItemStack facile à remplacer par un objet Oraxen.
 */
public final class Menus implements Listener {

    /** Inventaire ouvert par nos menus. Toutes les interactions y sont annulées puis traitées ici. */
    public static final class Holder implements InventoryHolder {
        private final UUID id;
        private final boolean collector;
        private final BlockPos pos;
        private final Map<Integer, java.util.function.Consumer<Player>> actions = new HashMap<>();
        private Inventory inventory;

        private Holder(UUID id, boolean collector, BlockPos pos) {
            this.id = id;
            this.collector = collector;
            this.pos = pos;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final SpawnerRushSpawners plugin;

    public Menus(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    private Items items() {
        return plugin.items();
    }

    // ================================================================== ouverture

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null) {
            return;
        }
        if (event.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) {
            return; // un plugin de protection (claims, WorldGuard…) a déjà refusé l'interaction
        }
        Block block = event.getClickedBlock();
        Optional<UUID> spawnerId = items().blockSpawnerId(block);
        Optional<UUID> collectorId = items().blockCollectorId(block);
        if (spawnerId.isEmpty() && collectorId.isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (player.isSneaking() && hand.getType().isBlock() && hand.getType() != Material.AIR) {
            return; // construire contre le bloc reste possible en s'accroupissant
        }
        // Bloque aussi les œufs d'apparition (changement de type du spawner) et l'interface vanilla du bloc.
        event.setCancelled(true);
        boolean collector = collectorId.isPresent();
        if (!player.hasPermission(collector ? Permissions.COLLECTOR_USE : Permissions.SPAWNER_USE)) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        open(player, collector ? collectorId.get() : spawnerId.get(), collector, BlockPos.of(block));
    }

    public void open(Player player, UUID id, boolean collector, BlockPos pos) {
        if (collector) {
            plugin.tasks().run(() -> plugin.service().viewCollector(id), view -> {
                if (view.isEmpty() || !view.get().data().placed() || !pos.equals(view.get().data().pos())) {
                    plugin.messages().send(player, "invalid-block");
                    return;
                }
                show(player, renderCollector(view.get(), pos));
            }, error -> plugin.messages().send(player, "error"));
        } else {
            plugin.tasks().run(() -> plugin.service().viewSpawner(id), view -> {
                if (view.isEmpty() || !view.get().data().placed() || !pos.equals(view.get().data().pos())) {
                    plugin.messages().send(player, "invalid-block");
                    return;
                }
                show(player, renderSpawner(view.get(), pos));
            }, error -> plugin.messages().send(player, "error"));
        }
    }

    private void show(Player player, Holder holder) {
        if (!player.isOnline()) {
            return;
        }
        // Rafraîchissement : si ce menu est déjà ouvert, on remplace son contenu sans fermer l'inventaire.
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder open
                && open.id.equals(holder.id) && open.inventory.getSize() == holder.inventory.getSize()) {
            open.actions.clear();
            open.actions.putAll(holder.actions);
            open.inventory.setContents(holder.inventory.getContents());
            return;
        }
        player.openInventory(holder.inventory);
    }

    // ================================================================== rendu

    private Holder renderSpawner(SpawnerService.SpawnerView view, BlockPos pos) {
        SpawnerData s = view.data();
        Holder holder = create(s.id(), false, pos, "spawner", plugin.messages().get("menu.spawner.title",
                value("mob", Items.mobName(s.mobType()))));
        TagResolver[] ph = items().spawnerPlaceholders(s, view.liveStored());
        Material egg = Material.matchMaterial(s.mobType() + "_SPAWN_EGG");
        put(holder, "spawner", "info", egg == null ? Material.SPAWNER : egg, "menu.spawner.info", s, ph);
        put(holder, "spawner", "production", Material.CLOCK, "menu.spawner.production", s, ph);
        put(holder, "spawner", "stored", Material.GOLD_NUGGET, "menu.spawner.stored", s, ph);
        put(holder, "spawner", "collector", s.linked() ? Material.HOPPER : Material.GRAY_DYE,
                s.linked() ? "menu.spawner.connected" : "menu.spawner.not-connected", s, ph);
        if (s.linked()) {
            put(holder, "spawner", "claim", Material.GRAY_DYE, "menu.spawner.claim-linked", s, ph);
        } else {
            int slot = put(holder, "spawner", "claim", Material.GOLD_INGOT, "menu.spawner.claim", s, ph);
            holder.actions.put(slot, player -> claimSpawner(player, holder, s));
        }
        closeButton(holder, "spawner");
        return holder;
    }

    private Holder renderCollector(SpawnerService.CollectorView view, BlockPos pos) {
        CollectorData c = view.data();
        Holder holder = create(c.id(), true, pos, "collector", plugin.messages().get("menu.collector.title"));
        TagResolver[] ph = {
                value("owner", c.ownerName() == null ? "-" : c.ownerName()),
                value("count", view.linkedSpawners()),
                value("stored", items().money(view.liveStored())),
                value("per_hour", items().money(view.perMinute().multiply(BigDecimal.valueOf(60)))),
                value("id", c.id().toString().substring(0, 8))
        };
        put(holder, "collector", "info", items().collectorMaterial(), "menu.collector.info", null, ph);
        put(holder, "collector", "spawners", Material.SPAWNER, "menu.collector.spawners", null, ph);
        put(holder, "collector", "stored", Material.GOLD_NUGGET, "menu.collector.stored", null, ph);
        put(holder, "collector", "production", Material.CLOCK, "menu.collector.production", null, ph);
        int slot = put(holder, "collector", "claim", Material.GOLD_INGOT, "menu.collector.claim", null, ph);
        holder.actions.put(slot, player -> claimCollector(player, holder, c));
        closeButton(holder, "collector");
        return holder;
    }

    private Holder create(UUID id, boolean collector, BlockPos pos, String menu, Component title) {
        Holder holder = new Holder(id, collector, pos);
        int size = plugin.getConfig().getInt("menus." + menu + ".size", 54);
        size = Math.max(9, Math.min(54, size - size % 9));
        holder.inventory = plugin.getServer().createInventory(holder, size, title);
        return holder;
    }

    /** Pose un élément à l'emplacement configuré ; renvoie l'emplacement. */
    private int put(Holder holder, String menu, String element, Material material, String textKey, SpawnerData s,
                    TagResolver[] placeholders) {
        ConfigurationSection slots = plugin.getConfig().getConfigurationSection("menus." + menu + ".slots");
        int slot = slots == null ? 0 : slots.getInt(element, 0);
        slot = Math.max(0, Math.min(holder.inventory.getSize() - 1, slot));
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        List<Component> lines = items().lines(textKey, s == null ? null : s.rarity(), placeholders);
        if (!lines.isEmpty()) {
            meta.displayName(lines.get(0));
            meta.lore(lines.subList(1, lines.size()));
        }
        item.setItemMeta(meta);
        holder.inventory.setItem(slot, item);
        return slot;
    }

    private void closeButton(Holder holder, String menu) {
        int slot = put(holder, menu, "close", Material.BARRIER, "menu.close", null, new TagResolver[0]);
        holder.actions.put(slot, Player::closeInventory);
    }

    // ================================================================== actions

    private void claimSpawner(Player player, Holder holder, SpawnerData s) {
        if (!player.hasPermission(Permissions.SPAWNER_CLAIM)) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        if (!plugin.policy().mayClaim(player, s.owner(), false)) {
            plugin.messages().send(player, "not-owner");
            return;
        }
        if (!plugin.tasks().acquire(s.id())) {
            return; // double clic : une récupération est déjà en cours
        }
        UUID playerId = player.getUniqueId();
        String name = player.getName();
        plugin.tasks().run(() -> plugin.service().claimSpawner(s.id(), playerId, name, s.owner()), result -> {
            plugin.tasks().release(s.id());
            claimMessage(player, result);
            open(player, s.id(), false, holder.pos);
        }, error -> {
            plugin.tasks().release(s.id());
            plugin.messages().send(player, "error");
        });
    }

    private void claimCollector(Player player, Holder holder, CollectorData c) {
        if (!player.hasPermission(Permissions.COLLECTOR_CLAIM)) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        if (!plugin.policy().mayClaim(player, c.owner(), true)) {
            plugin.messages().send(player, "not-owner");
            return;
        }
        if (!plugin.tasks().acquire(c.id())) {
            return;
        }
        UUID playerId = player.getUniqueId();
        String name = player.getName();
        plugin.tasks().run(() -> plugin.service().claimCollector(c.id(), playerId, name, c.owner()), result -> {
            plugin.tasks().release(c.id());
            claimMessage(player, result);
            open(player, c.id(), true, holder.pos);
        }, error -> {
            plugin.tasks().release(c.id());
            plugin.messages().send(player, "error");
        });
    }

    private void claimMessage(Player player, SpawnerService.ClaimResult result) {
        switch (result.status()) {
            case SUCCESS -> plugin.messages().send(player, "claimed", value("amount", items().money(result.claimed())));
            case NOTHING_TO_CLAIM -> plugin.messages().send(player, "nothing-to-claim");
            case BALANCE_LIMIT -> plugin.messages().send(player, "balance-limit");
            case NOT_OWNER -> plugin.messages().send(player, "not-owner");
            case LINKED -> plugin.messages().send(player, "claim-from-collector");
            case NOT_FOUND, INVALID_STATE -> plugin.messages().send(player, "invalid-block");
            default -> plugin.messages().send(player, "error");
        }
    }

    // ================================================================== protection de l'inventaire

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true); // aucun objet ne peut entrer ou sortir d'un menu
        if (event.getClickedInventory() == event.getView().getTopInventory()) {
            var action = holder.actions.get(event.getSlot());
            if (action != null && event.getWhoClicked() instanceof Player player) {
                action.accept(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
