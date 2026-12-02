package fr.helix.spawnerrush.spawners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.spawners.model.Rarity;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.nio.charset.StandardCharsets;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Calculs de production, de niveaux et de drop, et lecture de la configuration par défaut. */
class ProductionTest {

    static YamlConfiguration defaultConfig() {
        try (var in = ProductionTest.class.getClassLoader().getResourceAsStream("config.yml")) {
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static SpawnersSettings defaults() {
        return SpawnersSettings.from(defaultConfig(), Logger.getLogger("test"));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    void productionFollowsElapsedTime() {
        assertEquals(bd("5.000000"), Production.produced(bd("5"), 0, 60_000));
        assertEquals(bd("7.500000"), Production.produced(bd("5"), 0, 90_000));
        assertEquals(bd("21600.000000"), Production.produced(bd("5"), 0, 3L * 24 * 3600 * 1000), "3 days offline");
        assertEquals(bd("0.000000"), Production.produced(bd("5"), 60_000, 0), "clock going back produces nothing");
    }

    @Test
    void levelsMultiplyProductionByOneAndAHalf() {
        SpawnersSettings s = defaults();
        assertEquals(bd("5.000000"), s.perMinute("ZOMBIE", Rarity.COMMON, 1));
        assertEquals(bd("7.500000"), s.perMinute("ZOMBIE", Rarity.COMMON, 2));
        assertEquals(bd("11.250000"), s.perMinute("ZOMBIE", Rarity.COMMON, 3));
        assertEquals(bd("16.875000"), s.perMinute("ZOMBIE", Rarity.COMMON, 4));
    }

    /** Règle définitive (2026-12-02) : chaque mob éligible donne un spawner, quelle que soit sa rareté. */
    @Test
    void everyConfiguredNaturalMobAlwaysDropsItsSpawner() {
        SpawnersSettings s = defaults();
        assertFalse(s.mobs().isEmpty());
        for (String mob : s.mobs().keySet()) {
            assertTrue(s.dropsSpawner(mob), mob);
            if (!s.isBoss(mob)) {
                assertTrue(Production.eligible(s, mob, "NATURAL"), mob + " must always drop when natural");
            }
        }
        for (Rarity rarity : Rarity.values()) {
            assertNotNull(s.rarity(rarity), "rarity kept for production and color: " + rarity);
        }
    }

    /** Anciennes clés (drop-chance, looting-bonus-per-level) : ignorées, sans effet, avec un avertissement. */
    @Test
    void obsoleteDropKeysAreIgnoredWithAWarning() {
        YamlConfiguration yml = defaultConfig();
        yml.set("rarities.COMMON.drop-chance", 2.0);
        yml.set("mobs.ZOMBIE.drop-chance", 0.0);
        yml.set("drops.looting-bonus-per-level", 0.25);
        List<String> warnings = new ArrayList<>();
        Logger logger = Logger.getLogger("obsolete-keys-test");
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        SpawnersSettings s = SpawnersSettings.from(yml, logger);
        assertTrue(s.dropsSpawner("ZOMBIE"), "a drop-chance of 0 no longer prevents the drop");
        assertTrue(Production.eligible(s, "ZOMBIE", "NATURAL"));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("no longer used")), "warning: " + warnings);
        assertEquals(bd("5.000000"), s.perMinute("ZOMBIE", Rarity.COMMON, 1), "production unchanged");
    }

    /** Les valeurs de production et le multiplicateur de fusion ne changent pas (équilibrage en cours de révision). */
    @Test
    void productionValuesAreUnchanged() {
        SpawnersSettings s = defaults();
        assertEquals(0, bd("1.5").compareTo(s.levelMultiplier()));
    }

    @Test
    void claimableKeepsFractionsOfCents() {
        assertEquals(bd("16.87"), Production.claimable(bd("16.875000")));
        assertEquals(bd("1000.000000"), Production.capped(bd("999"), bd("5"), bd("1000")), "technical cap");
    }

    @Test
    void defaultConfigMatchesTheBrief() {
        SpawnersSettings s = defaults();
        String[][] expected = {
                {"COMMON", "5"}, {"UNCOMMON", "10"}, {"RARE", "25"},
                {"EPIC", "50"}, {"LEGENDARY", "100"}, {"MYTHIC", "250"}};
        for (String[] row : expected) {
            SpawnersSettings.RaritySettings r = s.rarity(Rarity.valueOf(row[0]));
            assertEquals(0, bd(row[1]).compareTo(r.productionPerMinute()), row[0]);
        }
        assertTrue(s.dropsSpawner("ZOMBIE"));
        assertFalse(s.dropsSpawner("VILLAGER"), "unlisted mobs never drop");
        assertNotNull(s.mob("ENDER_DRAGON"));
        assertTrue(s.isBoss("ENDER_DRAGON"));
        assertFalse(s.bossesEnabled() || s.raidEnabled() || s.trialSpawnerEnabled(), "special cases disabled by default");
        assertTrue(s.allowedSpawnReasons().contains("NATURAL"));
        assertFalse(s.allowedSpawnReasons().contains("SPAWNER"));
        assertFalse(s.allowedSpawnReasons().contains("SPAWNER_EGG"));
        assertFalse(s.allowedSpawnReasons().contains("BREEDING"));
        assertFalse(s.allowedSpawnReasons().contains("COMMAND"));
        assertEquals(10, s.ownerProtectionSeconds());
        assertTrue(s.placementDisabled("spawn"), "no spawners in the spawn world");
        assertFalse(s.placementDisabled("world"));
    }

    @Test
    void perMobOverridesWin() {
        YamlConfiguration yml = defaultConfig();
        yml.set("mobs.ZOMBIE.production-per-minute", 8);
        SpawnersSettings s = SpawnersSettings.from(yml, Logger.getLogger("test"));
        assertEquals(bd("12.000000"), s.perMinute("ZOMBIE", Rarity.COMMON, 2));
        assertEquals(bd("5.000000"), s.perMinute("SKELETON", Rarity.COMMON, 1));
    }

    @Test
    void onlyNaturalMobsAreEligibleAndSpecialCasesAreIsolated() {
        SpawnersSettings s = defaults();
        assertTrue(Production.eligible(s, "ZOMBIE", "NATURAL"));
        assertTrue(Production.eligible(s, "ZOMBIE", "CHUNK_GEN"));
        for (String reason : new String[] {"SPAWNER", "SPAWNER_EGG", "EGG", "BREEDING", "COMMAND", "CUSTOM", "DISPENSE_EGG",
                "SLIME_SPLIT", "BUILD_IRONGOLEM", "REINFORCEMENTS", "INFECTION", "CURED", "BUCKET", "DEFAULT"}) {
            assertFalse(Production.eligible(s, "ZOMBIE", reason), reason);
        }
        assertFalse(Production.eligible(s, "VILLAGER", "NATURAL"), "unlisted mob");
        assertFalse(Production.eligible(s, "PILLAGER", "RAID"), "raids disabled by default");
        assertFalse(Production.eligible(s, "ZOMBIE", "TRIAL_SPAWNER"), "trial spawners disabled by default");
        assertFalse(Production.eligible(s, "WITHER", "BUILD_WITHER"), "bosses disabled by default");
        assertFalse(Production.eligible(s, "ELDER_GUARDIAN", "CHUNK_GEN"), "boss even if natural");

        YamlConfiguration yml = defaultConfig();
        yml.set("special.raid.enabled", true);
        yml.set("special.trial-spawner.enabled", true);
        yml.set("special.bosses.enabled", true);
        SpawnersSettings on = SpawnersSettings.from(yml, Logger.getLogger("test"));
        assertTrue(Production.eligible(on, "PILLAGER", "RAID"));
        assertTrue(Production.eligible(on, "ZOMBIE", "TRIAL_SPAWNER"));
        assertTrue(Production.eligible(on, "WITHER", "BUILD_WITHER"));
    }

    @Test
    void configuredMobsAreRealEntityTypes() {
        for (String mob : defaults().mobs().keySet()) {
            org.bukkit.entity.EntityType.valueOf(mob);
        }
    }
}
