package fr.helix.spawnerrush.spawners.item;

import fr.helix.spawnerrush.core.message.Messages;
import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.economy.Money;
import fr.helix.spawnerrush.spawners.SpawnersSettings;
import fr.helix.spawnerrush.spawners.model.CollectorData;
import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Objets et blocs Spawner Rush. L'identité d'un spawner ou d'un collecteur est son UUID, stocké dans le
 * PersistentDataContainer de l'objet et du bloc ; tout le reste vient de la base.
 * Apparence volontairement neutre et temporaire : l'apparence finale (Oraxen) viendra de la direction artistique.
 */
public final class Items {

    private final NamespacedKey spawnerId;
    private final NamespacedKey spawnerMob;
    private final NamespacedKey spawnerLevel;
    private final NamespacedKey collectorId;
    private final NamespacedKey fusionPreview;
    private final NamespacedKey protectUntil;
    private final Messages messages;
    private final Supplier<SpawnersSettings> settings;
    private final Supplier<EconomyService> economy;

    public Items(Plugin plugin, Messages messages, Supplier<SpawnersSettings> settings, Supplier<EconomyService> economy) {
        this.spawnerId = new NamespacedKey(plugin, "spawner_id");
        this.spawnerMob = new NamespacedKey(plugin, "spawner_mob");
        this.spawnerLevel = new NamespacedKey(plugin, "spawner_level");
        this.collectorId = new NamespacedKey(plugin, "collector_id");
        this.fusionPreview = new NamespacedKey(plugin, "fusion_preview");
        this.protectUntil = new NamespacedKey(plugin, "protect_until");
        this.messages = messages;
        this.settings = settings;
        this.economy = economy;
    }

    // ------------------------------------------------------------------ textes

    /** "ZOMBIE_VILLAGER" → "Zombie Villager" */
    public static String mobName(String mobType) {
        StringBuilder out = new StringBuilder();
        for (String word : mobType.toLowerCase(Locale.ROOT).split("_")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }

    public String money(BigDecimal amount) {
        return Money.format(amount.setScale(2, RoundingMode.DOWN), economy.get().settings());
    }

    public String color(Rarity rarity) {
        return settings.get().rarity(rarity).color();
    }

    /** Remplace {@code <rarity_color>} (valeur de config de confiance) puis lit le MiniMessage. */
    public Component text(String raw, Rarity rarity, TagResolver... placeholders) {
        String withColor = rarity == null ? raw : raw.replace("<rarity_color>", color(rarity));
        return messages.parse(withColor, placeholders).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public List<Component> lines(String key, Rarity rarity, TagResolver... placeholders) {
        List<Component> lines = new ArrayList<>();
        for (String raw : messages.rawList(key)) {
            lines.add(text(raw, rarity, placeholders));
        }
        return lines;
    }

    public TagResolver[] spawnerPlaceholders(SpawnerData s, BigDecimal stored) {
        BigDecimal perHour = settings.get().perMinute(s.mobType(), s.rarity(), s.level()).multiply(BigDecimal.valueOf(60));
        return new TagResolver[] {
                Messages.value("mob", mobName(s.mobType())),
                Messages.value("rarity", s.rarity().displayName()),
                Messages.value("level", s.level()),
                Messages.value("per_hour", money(perHour)),
                Messages.value("stored", money(stored)),
                Messages.value("id", s.id().toString().substring(0, 8)),
                Messages.value("owner", s.ownerName() == null ? "-" : s.ownerName())
        };
    }

    // ------------------------------------------------------------------ spawners

    public ItemStack spawnerItem(SpawnerData s) {
        ItemStack item = new ItemStack(Material.SPAWNER);
        ItemMeta meta = item.getItemMeta();
        TagResolver[] ph = spawnerPlaceholders(s, s.stored());
        meta.displayName(text(messages.raw("item.spawner.name"), s.rarity(), ph));
        meta.lore(lines("item.spawner.lore", s.rarity(), ph));
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(spawnerId, PersistentDataType.STRING, s.id().toString());
        pdc.set(spawnerMob, PersistentDataType.STRING, s.mobType());
        pdc.set(spawnerLevel, PersistentDataType.INTEGER, s.level());
        item.setItemMeta(meta);
        return item;
    }

    /** Aperçu affiché dans la table de craft. Ne porte aucun identifiant : il ne peut jamais être récupéré tel quel. */
    public ItemStack fusionPreview(String mobType, Rarity rarity, int level) {
        ItemStack item = new ItemStack(Material.SPAWNER);
        ItemMeta meta = item.getItemMeta();
        TagResolver[] ph = {
                Messages.value("mob", mobName(mobType)),
                Messages.value("rarity", rarity.displayName()),
                Messages.value("level", level),
                Messages.value("per_hour", money(settings.get().perMinute(mobType, rarity, level).multiply(BigDecimal.valueOf(60))))
        };
        meta.displayName(text(messages.raw("item.fusion.name"), rarity, ph));
        meta.lore(lines("item.fusion.lore", rarity, ph));
        meta.getPersistentDataContainer().set(fusionPreview, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public Optional<UUID> spawnerId(ItemStack item) {
        return uuid(item, spawnerId);
    }

    /** Type et niveau inscrits sur l'objet (pour l'aperçu de fusion uniquement ; la base fait foi). */
    public Optional<String> spawnerMob(ItemStack item) {
        return item == null || !item.hasItemMeta() ? Optional.empty()
                : Optional.ofNullable(item.getItemMeta().getPersistentDataContainer().get(spawnerMob, PersistentDataType.STRING));
    }

    public int spawnerLevel(ItemStack item) {
        Integer level = item == null || !item.hasItemMeta() ? null
                : item.getItemMeta().getPersistentDataContainer().get(spawnerLevel, PersistentDataType.INTEGER);
        return level == null ? 0 : level;
    }

    public boolean isFusionPreview(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(fusionPreview, PersistentDataType.BYTE);
    }

    // ------------------------------------------------------------------ collecteurs

    public Material collectorMaterial() {
        Material material = Material.matchMaterial(settings.get().collectorMaterial());
        return material == null || !material.isBlock() ? Material.BEACON : material;
    }

    public ItemStack collectorItem(CollectorData c) {
        ItemStack item = new ItemStack(collectorMaterial());
        ItemMeta meta = item.getItemMeta();
        TagResolver[] ph = {
                Messages.value("stored", money(c.stored())),
                Messages.value("id", c.id().toString().substring(0, 8)),
                Messages.value("owner", c.ownerName() == null ? "-" : c.ownerName())
        };
        meta.displayName(text(messages.raw("item.collector.name"), null, ph));
        meta.lore(lines("item.collector.lore", null, ph));
        meta.getPersistentDataContainer().set(collectorId, PersistentDataType.STRING, c.id().toString());
        item.setItemMeta(meta);
        return item;
    }

    public Optional<UUID> collectorId(ItemStack item) {
        return uuid(item, collectorId);
    }

    /** L'objet est-il un spawner ou un collecteur Spawner Rush ? */
    public boolean isOurs(ItemStack item) {
        return spawnerId(item).isPresent() || collectorId(item).isPresent();
    }

    // ------------------------------------------------------------------ blocs

    public Optional<UUID> blockSpawnerId(Block block) {
        return block.getType() == Material.SPAWNER ? blockUuid(block, spawnerId) : Optional.empty();
    }

    public Optional<UUID> blockCollectorId(Block block) {
        return block.getType() == collectorMaterial() ? blockUuid(block, collectorId) : Optional.empty();
    }

    public void tagSpawnerBlock(Block block, UUID id) {
        tag(block, spawnerId, id);
    }

    public void tagCollectorBlock(Block block, UUID id) {
        tag(block, collectorId, id);
    }

    /** Retire l'identifiant d'un bloc (bloc copié en créatif, par exemple). */
    public void untag(Block block) {
        if (block.getState() instanceof TileState state) {
            state.getPersistentDataContainer().remove(spawnerId);
            state.getPersistentDataContainer().remove(collectorId);
            state.update(true, false);
        }
    }

    public boolean blockHasAnyTag(Block block) {
        return block.getState() instanceof TileState state
                && (state.getPersistentDataContainer().has(spawnerId) || state.getPersistentDataContainer().has(collectorId));
    }

    // ------------------------------------------------------------------ objets au sol

    public NamespacedKey protectUntilKey() {
        return protectUntil;
    }

    // ------------------------------------------------------------------ internes

    private void tag(Block block, NamespacedKey key, UUID id) {
        BlockState state = block.getState();
        if (state instanceof TileState tile) {
            tile.getPersistentDataContainer().set(key, PersistentDataType.STRING, id.toString());
            tile.update(true, false);
        }
    }

    private static Optional<UUID> blockUuid(Block block, NamespacedKey key) {
        if (!(block.getState() instanceof TileState state)) {
            return Optional.empty();
        }
        return parse(state.getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    private static Optional<UUID> uuid(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) {
            return Optional.empty();
        }
        return parse(item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    private static Optional<UUID> parse(String raw) {
        try {
            return raw == null ? Optional.empty() : Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
