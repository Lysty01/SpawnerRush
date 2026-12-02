package fr.helix.spawnerrush.spawners.listener;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.spawners.Permissions;
import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.model.BlockPos;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.model.SpawnerKind;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import fr.helix.spawnerrush.spawners.storage.SpawnerService.Status;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Pose et casse des spawners et collecteurs.
 * <ul>
 *   <li>Pose : le bloc apparaît tout de suite, puis la base valide l'identifiant. En cas de refus, le bloc est retiré.</li>
 *   <li>Casse : l'événement est annulé, la base règle la production, puis le bloc est retiré et l'objet lâché.
 *       En cas d'erreur MariaDB, rien ne change.</li>
 * </ul>
 */
public final class BlockListener implements Listener {

    private final SpawnerRushSpawners plugin;

    public BlockListener(SpawnerRushSpawners plugin) {
        this.plugin = plugin;
    }

    private Items items() {
        return plugin.items();
    }

    // ================================================================== pose

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        ItemStack hand = event.getItemInHand();
        Block block = event.getBlockPlaced();
        Optional<UUID> spawnerId = items().spawnerId(hand);
        Optional<UUID> collectorId = items().collectorId(hand);
        Optional<SpawnerKind> stack = items().stackKind(hand);
        if (stack.isPresent()) {
            placeStacked(event, stack.get());
            return;
        }
        if (spawnerId.isEmpty() && collectorId.isEmpty()) {
            // Bloc copié en créatif avec les données d'un vrai spawner : on retire l'identifiant.
            if (block.getType() == Material.SPAWNER || block.getType() == items().collectorMaterial()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (items().blockHasAnyTag(block)) {
                        items().untag(block);
                    }
                });
            }
            return;
        }
        Player player = event.getPlayer();
        boolean collector = collectorId.isPresent();
        UUID id = collector ? collectorId.get() : spawnerId.get();
        BlockPos pos = BlockPos.of(block);

        if (!player.hasPermission(collector ? Permissions.COLLECTOR_PLACE : Permissions.SPAWNER_PLACE)) {
            event.setCancelled(true);
            plugin.messages().send(player, "no-permission");
            return;
        }
        if (plugin.settings().placementDisabled(block.getWorld().getName())) {
            event.setCancelled(true); // monde protégé (spawn…) : interdit pour tout le monde
            plugin.messages().send(player, collector ? "disabled-world-collector" : "disabled-world-spawner");
            return;
        }
        if (!plugin.policy().mayPlace(player, pos, collector)) {
            event.setCancelled(true);
            plugin.messages().send(player, "cannot-place-here");
            return;
        }
        if (!plugin.tasks().acquire(id)) {
            event.setCancelled(true);
            return;
        }

        ItemStack refund = hand.clone();
        refund.setAmount(1);
        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        if (collector) {
            items().tagCollectorBlock(block, id);
        } else {
            configureSpawner(block, items().spawnerMob(hand).orElse("PIG"), id);
        }

        UUID playerId = player.getUniqueId();
        String name = player.getName();
        if (collector) {
            plugin.tasks().run(() -> plugin.service().placeCollector(id, pos, playerId, name), result -> {
                plugin.tasks().release(id);
                if (result.success()) {
                    plugin.messages().send(player, "collector-placed", value("count", result.linked()));
                    return;
                }
                refusePlacement(player, block, id, pos, result.status(), refund, creative, true);
            }, error -> failPlacement(player, block, id, refund, creative));
        } else {
            plugin.tasks().run(() -> plugin.service().place(id, pos, playerId, name), result -> {
                plugin.tasks().release(id);
                if (result.success()) {
                    SpawnerData s = result.spawner();
                    configureSpawner(block, s.mobType(), id); // la base fait foi sur le type
                    plugin.messages().send(player, s.linked() ? "spawner-placed-linked" : "spawner-placed",
                            value("mob", Items.mobName(s.mobType())), value("level", s.level()));
                    return;
                }
                refusePlacement(player, block, id, pos, result.status(), refund, creative, false);
            }, error -> failPlacement(player, block, id, refund, creative));
        }
    }

    /**
     * Pose depuis une pile de spawners vides : le bloc apparaît tout de suite (sans identifiant), puis la base consomme
     * un spawner vide de cette sorte. La position reste réservée jusqu'à la réponse (personne ne peut casser le bloc).
     */
    private void placeStacked(BlockPlaceEvent event, SpawnerKind kind) {
        Player player = event.getPlayer();
        Block block = event.getBlockPlaced();
        BlockPos pos = BlockPos.of(block);
        if (!player.hasPermission(Permissions.SPAWNER_PLACE)) {
            event.setCancelled(true);
            plugin.messages().send(player, "no-permission");
            return;
        }
        if (plugin.settings().placementDisabled(block.getWorld().getName())) {
            event.setCancelled(true);
            plugin.messages().send(player, "disabled-world-spawner");
            return;
        }
        if (!plugin.policy().mayPlace(player, pos, false)) {
            event.setCancelled(true);
            plugin.messages().send(player, "cannot-place-here");
            return;
        }
        UUID reservation = reservation(pos);
        if (!plugin.tasks().acquire(reservation)) {
            event.setCancelled(true);
            return;
        }
        ItemStack refund = items().stackItem(kind, 1);
        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        configureSpawner(block, kind.mobType(), null);

        UUID playerId = player.getUniqueId();
        String name = player.getName();
        plugin.tasks().run(() -> plugin.service().placeStacked(kind, pos, playerId, name), result -> {
            plugin.tasks().release(reservation);
            boolean blockStillOurs = block.getType() == Material.SPAWNER && items().blockSpawnerId(block).isEmpty();
            if (result.success()) {
                SpawnerData s = result.spawner();
                configureSpawner(block, s.mobType(), s.id());
                plugin.messages().send(player, s.linked() ? "spawner-placed-linked" : "spawner-placed",
                        value("mob", Items.mobName(s.mobType())), value("level", s.level()));
                return;
            }
            if (blockStillOurs) {
                block.setType(Material.AIR);
            }
            if (result.status() == Status.INVALID_STATE) {
                // Plus aucun spawner vide de cette sorte en base : l'objet est une copie, il est confisqué.
                plugin.messages().send(player, "invalid-item");
                plugin.getLogger().warning(name + " tried to place a stacked " + kind + " spawner but none exists in the"
                        + " database (duplicated item?) at " + pos + ". Item removed.");
                plugin.tasks().run(() -> {
                    plugin.service().logEvent(SpawnerService.SPAWNER, new UUID(0, 0), "DUPLICATE_REJECTED", name, pos,
                            "stacked " + kind);
                    return null;
                }, ignored -> { }, ignored -> { });
                return;
            }
            giveBack(player, refund, creative, block.getLocation());
            plugin.messages().send(player, result.status() == Status.LOCATION_TAKEN ? "location-taken" : "error");
        }, error -> {
            plugin.tasks().release(reservation);
            if (block.getType() == Material.SPAWNER && items().blockSpawnerId(block).isEmpty()) {
                block.setType(Material.AIR);
            }
            giveBack(player, refund, creative, block.getLocation());
            plugin.messages().send(player, "error");
        });
    }

    /** Clé de réservation d'une position pendant une pose en cours. */
    private static UUID reservation(BlockPos pos) {
        return UUID.nameUUIDFromBytes(("place:" + pos).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private void refusePlacement(Player player, Block block, UUID id, BlockPos pos, Status status, ItemStack refund,
                                 boolean creative, boolean collector) {
        removeIfTagged(block, id, collector);
        switch (status) {
            case NOT_FOUND, INVALID_STATE -> {
                // Objet dupliqué, déjà posé, fusionné ou falsifié : il est confisqué.
                plugin.messages().send(player, "invalid-item");
                String type = collector ? SpawnerService.COLLECTOR : SpawnerService.SPAWNER;
                plugin.tasks().run(() -> {
                    plugin.service().logEvent(type, id, "DUPLICATE_REJECTED", player.getName(), pos, status.name());
                    return null;
                }, ignored -> { }, ignored -> { });
                plugin.getLogger().warning(player.getName() + " tried to place an invalid " + type.toLowerCase()
                        + " item " + id + " (" + status + ") at " + pos + ". Item removed.");
            }
            case CHUNK_TAKEN -> {
                giveBack(player, refund, creative, block.getLocation());
                plugin.messages().send(player, "collector-chunk-taken");
            }
            default -> {
                giveBack(player, refund, creative, block.getLocation());
                plugin.messages().send(player, status == Status.LOCATION_TAKEN ? "location-taken" : "error");
            }
        }
    }

    private void failPlacement(Player player, Block block, UUID id, ItemStack refund, boolean creative) {
        plugin.tasks().release(id);
        removeIfTagged(block, id, refund.getType() != Material.SPAWNER);
        giveBack(player, refund, creative, block.getLocation());
        plugin.messages().send(player, "error");
    }

    private void giveBack(Player player, ItemStack item, boolean creative, Location fallback) {
        if (creative) {
            return; // en créatif, l'objet n'a pas été consommé
        }
        if (player.isOnline()) {
            player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
        } else {
            fallback.getWorld().dropItem(fallback.toCenterLocation(), item);
        }
    }

    private void removeIfTagged(Block block, UUID id, boolean collector) {
        Optional<UUID> current = collector ? items().blockCollectorId(block) : items().blockSpawnerId(block);
        if (current.isPresent() && current.get().equals(id)) {
            block.setType(Material.AIR);
        }
    }

    /** Spawner inerte : il affiche le mob mais ne fait jamais apparaître d'entité. */
    private void configureSpawner(Block block, String mobType, UUID id) {
        if (block.getState() instanceof CreatureSpawner spawner) {
            try {
                spawner.setSpawnedType(EntityType.valueOf(mobType));
            } catch (IllegalArgumentException ignored) {
                // type inconnu : spawner vide
            }
            spawner.setRequiredPlayerRange(0);
            spawner.setMaxNearbyEntities(0);
            spawner.update(true, false);
        }
        if (id != null) {
            items().tagSpawnerBlock(block, id);
        }
    }

    // ================================================================== casse

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (plugin.tasks().isBusy(reservation(BlockPos.of(block)))) {
            event.setCancelled(true); // pose depuis une pile en cours de validation
            return;
        }
        Optional<UUID> spawnerId = items().blockSpawnerId(block);
        Optional<UUID> collectorId = items().blockCollectorId(block);
        if (spawnerId.isEmpty() && collectorId.isEmpty()) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        boolean collector = collectorId.isPresent();
        UUID id = collector ? collectorId.get() : spawnerId.get();
        BlockPos pos = BlockPos.of(block);

        if (!player.hasPermission(collector ? Permissions.COLLECTOR_BREAK : Permissions.SPAWNER_BREAK)) {
            plugin.messages().send(player, "no-permission");
            return;
        }
        if (plugin.settings().requirePickaxe() && !Tag.ITEMS_PICKAXES.isTagged(player.getInventory().getItemInMainHand().getType())) {
            plugin.messages().send(player, "pickaxe-required");
            return;
        }
        if (!plugin.tasks().acquire(id)) {
            return;
        }

        Callable<UUID> owner = collector
                ? () -> plugin.service().viewCollector(id).map(v -> v.data().owner()).orElse(null)
                : () -> plugin.service().viewSpawner(id).map(v -> v.data().owner()).orElse(null);
        plugin.tasks().run(owner, ownerId -> {
            if (!plugin.policy().mayBreak(player, ownerId, pos, collector)) {
                plugin.tasks().release(id);
                plugin.messages().send(player, "cannot-break");
                return;
            }
            if (collector) {
                breakCollector(player, block, id, pos);
            } else {
                breakSpawner(player, block, id, pos);
            }
        }, error -> {
            plugin.tasks().release(id);
            plugin.messages().send(player, "error");
        });
    }

    private void breakSpawner(Player player, Block block, UUID id, BlockPos pos) {
        String name = player.getName();
        plugin.tasks().run(() -> plugin.service().breakSpawner(id, pos, name), result -> {
            plugin.tasks().release(id);
            switch (result.status()) {
                case SUCCESS -> {
                    if (items().blockSpawnerId(block).filter(id::equals).isPresent()) {
                        block.setType(Material.AIR);
                    }
                    SpawnerData s = result.spawner();
                    plugin.drop(block.getLocation().toCenterLocation(), items().spawnerItem(s), player.getUniqueId());
                    plugin.messages().send(player, "spawner-broken", value("mob", Items.mobName(s.mobType())),
                            value("level", s.level()), value("stored", items().money(s.stored())));
                }
                case ERROR -> plugin.messages().send(player, "error");
                default -> invalidBlock(player, block, id, pos, result.status(), SpawnerService.SPAWNER);
            }
        }, error -> {
            plugin.tasks().release(id);
            plugin.messages().send(player, "error");
        });
    }

    private void breakCollector(Player player, Block block, UUID id, BlockPos pos) {
        String name = player.getName();
        plugin.tasks().run(() -> plugin.service().breakCollector(id, pos, name), result -> {
            plugin.tasks().release(id);
            switch (result.status()) {
                case SUCCESS -> {
                    if (items().blockCollectorId(block).filter(id::equals).isPresent()) {
                        block.setType(Material.AIR);
                    }
                    plugin.drop(block.getLocation().toCenterLocation(), items().collectorItem(result.collector()), player.getUniqueId());
                    plugin.messages().send(player, "collector-broken", value("count", result.linked()),
                            value("stored", items().money(result.collector().stored())));
                }
                case ERROR -> plugin.messages().send(player, "error");
                default -> invalidBlock(player, block, id, pos, result.status(), SpawnerService.COLLECTOR);
            }
        }, error -> {
            plugin.tasks().release(id);
            plugin.messages().send(player, "error");
        });
    }

    /** Bloc qui ne correspond pas à la base (copie, objet déjà ailleurs, désynchronisation) : retiré sans rien lâcher. */
    private void invalidBlock(Player player, Block block, UUID id, BlockPos pos, Status status, String type) {
        block.setType(Material.AIR);
        plugin.messages().send(player, "invalid-block");
        plugin.getLogger().warning("Removed an invalid " + type.toLowerCase() + " block " + id + " at " + pos
                + " (" + status + "). Use /srspawner history " + id + " to investigate.");
        String actor = player.getName();
        plugin.tasks().run(() -> {
            plugin.service().logEvent(type, id, "INVALID_BLOCK_REMOVED", actor, pos, status.name());
            return null;
        }, ignored -> { }, ignored -> { });
    }

    // ================================================================== protections

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isOurs);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isOurs);
    }

    /** Filet de sécurité : nos spawners ne font jamais apparaître de mob. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        if (event.getSpawner() != null && items().blockSpawnerId(event.getSpawner().getBlock()).isPresent()) {
            event.setCancelled(true);
        }
    }

    private boolean isOurs(Block block) {
        return items().blockSpawnerId(block).isPresent() || items().blockCollectorId(block).isPresent();
    }
}
