package fr.helix.spawnerrush.spawners;

import fr.helix.spawnerrush.spawners.model.Rarity;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;

/** Réglages de SR-Spawners (config.yml). Aucune valeur d'équilibrage n'est codée en dur. */
public final class SpawnersSettings {

    /** Valeurs d'une rareté. Le drop est toujours de 100 % : la rareté ne règle que la production et la couleur. */
    public record RaritySettings(BigDecimal productionPerMinute, String color) {
    }

    /** Valeurs d'un type de mob. Les surcharges sont null si absentes. */
    public record MobSettings(Rarity rarity, BigDecimal productionPerMinute) {
    }

    /** Qui peut récupérer l'argent d'un spawner ou d'un collecteur posé. */
    public enum ClaimAccess { OWNER, ANYONE }

    /** Quels spawners se relient automatiquement au collecteur du chunk. */
    public enum LinkMode { SAME_OWNER, ANY }

    private final Map<Rarity, RaritySettings> rarities;
    private final Map<String, MobSettings> mobs;
    private final BigDecimal levelMultiplier;
    private final int ownerProtectionSeconds;
    private final boolean allowCreativeKills;
    private final Set<String> allowedSpawnReasons;
    private final boolean bossesEnabled;
    private final Set<String> bosses;
    private final boolean raidEnabled;
    private final boolean trialSpawnerEnabled;
    private final boolean requirePickaxe;
    private final Set<String> disabledWorlds;
    private final ClaimAccess claimAccess;
    private final LinkMode linkMode;
    private final String collectorMaterial;
    private final boolean protectDroppedItems;
    private final BigDecimal maxStored;

    /** Exposant au-delà duquel la production dépasse toujours la limite de stockage (1,5^4096 ≈ 10^721). */
    private static final int MAX_EXPONENT = 4096;

    private SpawnersSettings(Map<Rarity, RaritySettings> rarities, Map<String, MobSettings> mobs, BigDecimal levelMultiplier,
                             int ownerProtectionSeconds, boolean allowCreativeKills,
                             Set<String> allowedSpawnReasons, boolean bossesEnabled, Set<String> bosses, boolean raidEnabled,
                             boolean trialSpawnerEnabled, boolean requirePickaxe, Set<String> disabledWorlds, ClaimAccess claimAccess, LinkMode linkMode,
                             String collectorMaterial, boolean protectDroppedItems, BigDecimal maxStored) {
        this.rarities = rarities;
        this.mobs = mobs;
        this.levelMultiplier = levelMultiplier;
        this.ownerProtectionSeconds = ownerProtectionSeconds;
        this.allowCreativeKills = allowCreativeKills;
        this.allowedSpawnReasons = allowedSpawnReasons;
        this.bossesEnabled = bossesEnabled;
        this.bosses = bosses;
        this.raidEnabled = raidEnabled;
        this.trialSpawnerEnabled = trialSpawnerEnabled;
        this.requirePickaxe = requirePickaxe;
        this.disabledWorlds = disabledWorlds;
        this.claimAccess = claimAccess;
        this.linkMode = linkMode;
        this.collectorMaterial = collectorMaterial;
        this.protectDroppedItems = protectDroppedItems;
        this.maxStored = maxStored;
    }

    /** Lit config.yml. Les entrées invalides sont ignorées avec un avertissement. */
    public static SpawnersSettings from(ConfigurationSection c, Logger logger) {
        Map<Rarity, RaritySettings> rarities = new EnumMap<>(Rarity.class);
        for (Rarity rarity : Rarity.values()) {
            ConfigurationSection r = c.getConfigurationSection("rarities." + rarity.name());
            if (r == null) {
                logger.warning("Missing rarities." + rarity.name() + " in config.yml, using $0.");
            }
            rarities.put(rarity, new RaritySettings(
                    positive(r == null ? null : r.getString("production-per-minute"), BigDecimal.ZERO),
                    r == null ? "<white>" : r.getString("color", "<white>")));
        }

        Map<String, MobSettings> mobs = new HashMap<>();
        ConfigurationSection mobSection = c.getConfigurationSection("mobs");
        if (mobSection != null) {
            for (String key : mobSection.getKeys(false)) {
                ConfigurationSection m = mobSection.getConfigurationSection(key);
                String rarityName = m == null ? null : m.getString("rarity");
                Rarity rarity;
                try {
                    rarity = Rarity.valueOf(String.valueOf(rarityName).toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    logger.warning("mobs." + key + ": unknown rarity '" + rarityName + "', entry ignored.");
                    continue;
                }
                mobs.put(key.toUpperCase(Locale.ROOT), new MobSettings(rarity,
                        m.isSet("production-per-minute") ? positive(m.getString("production-per-minute"), null) : null));
            }
        }

        warnObsoleteDropKeys(c, logger);
        Set<String> reasons = upper(c.getStringList("drops.allowed-spawn-reasons"));
        ClaimAccess access = parseEnum(ClaimAccess.class, c.getString("spawner.claim-access"), ClaimAccess.OWNER, logger);
        LinkMode linkMode = parseEnum(LinkMode.class, c.getString("collector.link-mode"), LinkMode.SAME_OWNER, logger);

        return new SpawnersSettings(rarities, mobs,
                positive(c.getString("level-multiplier"), new BigDecimal("1.5")).max(BigDecimal.ONE),
                Math.max(0, c.getInt("drops.owner-protection-seconds", 10)),
                c.getBoolean("drops.allow-creative-kills", false),
                reasons,
                c.getBoolean("special.bosses.enabled", false),
                upper(c.getStringList("special.bosses.mobs")),
                c.getBoolean("special.raid.enabled", false),
                c.getBoolean("special.trial-spawner.enabled", false),
                c.getBoolean("spawner.require-pickaxe", true),
                Set.copyOf(c.getStringList("spawner.disabled-worlds")),
                access, linkMode,
                c.getString("collector.block", "BEACON").toUpperCase(Locale.ROOT),
                c.getBoolean("items.protect-dropped", true),
                positive(c.getString("limits.max-stored"), new BigDecimal("1000000000000000000")));
    }

    // ------------------------------------------------------------------ production

    public RaritySettings rarity(Rarity rarity) {
        return rarities.get(rarity);
    }

    public MobSettings mob(String mobType) {
        return mobs.get(mobType.toUpperCase(Locale.ROOT));
    }

    public Map<String, MobSettings> mobs() {
        return Map.copyOf(mobs);
    }

    /** Production par minute au niveau 1 : surcharge du mob, sinon valeur de la rareté. */
    public BigDecimal basePerMinute(String mobType, Rarity rarity) {
        MobSettings mob = mob(mobType);
        if (mob != null && mob.productionPerMinute() != null) {
            return mob.productionPerMinute();
        }
        return rarities.get(rarity).productionPerMinute();
    }

    /** Production par minute au niveau donné : base × multiplicateur^(niveau − 1). */
    public BigDecimal perMinute(String mobType, Rarity rarity, int level) {
        // Aucun niveau maximum. Au-delà de quelques centaines de niveaux, la production dépasse de loin la limite
        // technique de stockage : l'exposant est borné pour garder un calcul instantané, puis le résultat est plafonné.
        int exponent = Math.max(0, Math.min(level - 1, MAX_EXPONENT));
        BigDecimal value = basePerMinute(mobType, rarity).multiply(levelMultiplier.pow(exponent, MathContext.DECIMAL64));
        return value.min(maxStored).setScale(6, RoundingMode.DOWN);
    }

    /** Le mob donne-t-il un spawner ? Tout mob listé dans `mobs` en donne un à chaque kill éligible (100 %). */
    public boolean dropsSpawner(String mobType) {
        return mob(mobType) != null;
    }

    // ------------------------------------------------------------------ accès

    public BigDecimal levelMultiplier() {
        return levelMultiplier;
    }

    public int ownerProtectionSeconds() {
        return ownerProtectionSeconds;
    }

    public boolean allowCreativeKills() {
        return allowCreativeKills;
    }

    public Set<String> allowedSpawnReasons() {
        return allowedSpawnReasons;
    }

    public boolean bossesEnabled() {
        return bossesEnabled;
    }

    public boolean isBoss(String mobType) {
        return bosses.contains(mobType.toUpperCase(Locale.ROOT));
    }

    public boolean raidEnabled() {
        return raidEnabled;
    }

    public boolean trialSpawnerEnabled() {
        return trialSpawnerEnabled;
    }

    public boolean requirePickaxe() {
        return requirePickaxe;
    }

    /** Mondes où la pose de spawners et de collecteurs est interdite (noms exacts, sensibles à la casse). */
    public boolean placementDisabled(String world) {
        return disabledWorlds.contains(world);
    }

    public ClaimAccess claimAccess() {
        return claimAccess;
    }

    public LinkMode linkMode() {
        return linkMode;
    }

    public String collectorMaterial() {
        return collectorMaterial;
    }

    public boolean protectDroppedItems() {
        return protectDroppedItems;
    }

    public BigDecimal maxStored() {
        return maxStored;
    }

    // ------------------------------------------------------------------ lecture

    /**
     * Depuis la décision définitive du 2026-12-02, chaque mob éligible donne un spawner à 100 % et Looting n'a plus
     * d'effet. Les anciennes clés (drop-chance, looting-bonus-per-level) sont ignorées : on le signale une fois.
     */
    private static void warnObsoleteDropKeys(ConfigurationSection c, Logger logger) {
        boolean obsolete = c.isSet("drops.looting-bonus-per-level");
        for (String path : c.getKeys(true)) {
            obsolete |= path.endsWith(".drop-chance");
        }
        if (obsolete) {
            logger.warning("config.yml: 'drop-chance' and 'drops.looting-bonus-per-level' are no longer used. "
                    + "Every eligible mob now drops exactly one spawner (100 %). You can remove these keys.");
        }
        if (c.isSet("limits.max-level")) {
            logger.warning("config.yml: 'limits.max-level' is no longer used. Spawner levels have no maximum. You can remove this key.");
        }
    }

    private static BigDecimal number(String raw, BigDecimal fallback) {
        try {
            return raw == null ? fallback : new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static BigDecimal positive(String raw, BigDecimal fallback) {
        BigDecimal value = number(raw, fallback);
        return value == null ? null : value.max(BigDecimal.ZERO);
    }

    private static Set<String> upper(List<String> values) {
        Set<String> set = new HashSet<>();
        values.forEach(v -> set.add(v.toUpperCase(Locale.ROOT)));
        return Set.copyOf(set);
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, E fallback, Logger logger) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            logger.warning("Unknown value '" + raw + "' for " + type.getSimpleName() + ", using " + fallback + ".");
            return fallback;
        }
    }
}
