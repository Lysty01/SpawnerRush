package fr.helix.spawnerrush.spawners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Chaque permission du code est déclarée dans plugin.yml, avec le bon défaut et le bon regroupement. */
class PermissionsTest {

    private static YamlConfiguration yml;

    @BeforeAll
    static void load() throws Exception {
        try (var in = PermissionsTest.class.getClassLoader().getResourceAsStream("plugin.yml")) {
            yml = new YamlConfiguration();
            yml.options().pathSeparator('/'); // les nœuds contiennent des points
            yml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static List<String> nodes() throws IllegalAccessException {
        List<String> nodes = new ArrayList<>();
        for (Field f : Permissions.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                nodes.add((String) f.get(null));
            }
        }
        return nodes;
    }

    @Test
    void descriptor() {
        assertEquals(SpawnerRushSpawners.class.getName(), yml.getString("main"));
        assertEquals(List.of("SpawnerRush-Core", "SpawnerRush-Economy"), yml.getStringList("depend"));
        assertFalse(yml.saveToString().contains("${"));
        assertNotNull(yml.getConfigurationSection("commands/srspawner"));
        assertNotNull(yml.getConfigurationSection("commands/srcollector"));
    }

    @Test
    void everyPermissionIsDeclaredWithTheRightDefault() throws IllegalAccessException {
        for (String node : nodes()) {
            ConfigurationSection section = yml.getConfigurationSection("permissions/" + node);
            assertNotNull(section, "undeclared permission: " + node);
            boolean admin = node.contains(".admin") || node.contains(".bypass.");
            assertEquals(admin ? "op" : "true", section.getString("default"), node);
        }
    }

    @Test
    void adminParentsGrantEverySubcommand() throws IllegalAccessException {
        for (String parent : new String[] {Permissions.SPAWNER_ADMIN, Permissions.COLLECTOR_ADMIN}) {
            ConfigurationSection children = yml.getConfigurationSection("permissions/" + parent + "/children");
            assertNotNull(children, parent);
            for (String node : nodes()) {
                if (node.startsWith(parent + ".")) {
                    assertTrue(children.getBoolean(node), parent + " must grant " + node);
                }
            }
        }
    }
}
