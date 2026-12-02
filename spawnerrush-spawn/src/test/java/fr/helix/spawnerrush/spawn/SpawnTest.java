package fr.helix.spawnerrush.spawn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeSet;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Règles de SR-Spawn testables sans serveur : position sûre, déplacement, permissions, messages, configuration. */
class SpawnTest {

    @Test
    void safeLocationRules() {
        assertTrue(Safety.isSafe(64, -64, 320, true, true, false, false));
        assertFalse(Safety.isSafe(64, -64, 320, false, true, false, false), "feet inside a block");
        assertFalse(Safety.isSafe(64, -64, 320, true, false, false, false), "head inside a block");
        assertFalse(Safety.isSafe(64, -64, 320, true, true, true, false), "standing in lava or fire");
        assertFalse(Safety.isSafe(-70, -64, 320, true, true, false, false), "below the world");
        assertFalse(Safety.isSafe(319, -64, 320, true, true, false, false), "head above the world");
        assertTrue(Safety.dangerous(Material.LAVA));
        assertFalse(Safety.dangerous(Material.AIR));
    }

    @Test
    void onlyChangingBlockCancelsTheTeleport() {
        assertFalse(Safety.changedBlock(10, 64, 10, 10, 64, 10), "turning the head is not a move");
        assertTrue(Safety.changedBlock(10, 64, 10, 11, 64, 10));
        assertTrue(Safety.changedBlock(10, 64, 10, 10, 65, 10), "jumping to another block counts");
    }

    private static YamlConfiguration resource(String name) throws Exception {
        try (var in = SpawnTest.class.getClassLoader().getResourceAsStream(name)) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().pathSeparator('/');
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return yaml;
        }
    }

    @Test
    void spawnCommandIsForEveryoneAndExtrasAreOpOnly() throws Exception {
        YamlConfiguration yml = resource("plugin.yml");
        assertEquals(SpawnerRushSpawn.class.getName(), yml.getString("main"));
        assertNotNull(yml.getConfigurationSection("commands/spawn"));
        assertEquals("true", yml.getString("permissions/" + SpawnerRushSpawn.USE + "/default"));
        assertEquals("op", yml.getString("permissions/" + SpawnerRushSpawn.BYPASS_DELAY + "/default"));
        assertEquals("op", yml.getString("permissions/" + SpawnerRushSpawn.OTHERS + "/default"));
        assertEquals(List.of("SpawnerRush-Core"), yml.getStringList("depend"));
    }

    @Test
    void defaultConfigMatchesTheBrief() throws Exception {
        YamlConfiguration config = resource("config.yml");
        assertEquals("spawn", config.getString("spawn-world"));
        assertEquals(5, config.getInt("teleport-delay-seconds"));
        assertTrue(config.getBoolean("cancel-on-move"));
        assertTrue(config.getBoolean("cancel-on-damage"));
        assertTrue(config.getBoolean("join/fix-invalid-location"));
        assertTrue(config.getBoolean("void-rescue/enabled"), "no item lost in the void around the spawn island");
        assertEquals(-64, config.getInt("void-rescue/below-y"));
    }

    @Test
    void everyUsedMessageKeyExists() throws Exception {
        TreeSet<String> used = MessageKeys.usedKeys();
        assertTrue(used.containsAll(List.of("teleport-pending", "already-pending", "spawn-unavailable")),
                "scanner sanity check: " + used);
        // Clés transmises par les méthodes teleportNow(...) et cancel(...), invisibles pour le scanner
        used.addAll(List.of("teleported", "relocated", "void-rescued", "cancelled-move", "cancelled-damage", "blocked-combat"));
        assertEquals(List.of(), MessageKeys.missing(used, MessageKeys.bundledMessages()));
    }
}
