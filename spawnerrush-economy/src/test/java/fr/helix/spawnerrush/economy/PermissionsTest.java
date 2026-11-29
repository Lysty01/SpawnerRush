package fr.helix.spawnerrush.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Vérifie que chaque commande et chaque permission du code est déclarée correctement dans plugin.yml. */
class PermissionsTest {

    private static YamlConfiguration yml;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = PermissionsTest.class.getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in);
            // les nœuds de permission contiennent des points : on utilise "/" comme séparateur de chemin
            yml = new YamlConfiguration();
            yml.options().pathSeparator('/');
            yml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static List<String> codePermissions() throws IllegalAccessException {
        List<String> nodes = new ArrayList<>();
        for (Field f : Permissions.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                nodes.add((String) f.get(null));
            }
        }
        return nodes;
    }

    @Test
    void descriptorBasics() {
        assertEquals(SpawnerRushEconomy.class.getName(), yml.getString("main"));
        assertEquals(List.of("SpawnerRush-Core"), yml.getStringList("depend"));
        assertTrue(yml.getStringList("softdepend").containsAll(List.of("Vault", "PlaceholderAPI")));
        assertFalse(yml.saveToString().contains("${"));
    }

    @Test
    void everyCodePermissionIsDeclared() throws IllegalAccessException {
        for (String node : codePermissions()) {
            assertNotNull(yml.getConfigurationSection("permissions/" + node), "undeclared permission: " + node);
        }
    }

    @Test
    void playerCommandsHaveTheirOwnPermission() {
        Map<String, String> expected = Map.of(
                "balance", Permissions.BALANCE,
                "pay", Permissions.PAY,
                "baltop", Permissions.BALTOP);
        expected.forEach((command, node) -> {
            assertEquals(node, yml.getString("commands/" + command + "/permission"), command);
            assertEquals("true", yml.getString("permissions/" + node + "/default"), node + " is a player permission");
        });
        // /eco vérifie une permission par sous-commande dans le code
        assertNull(yml.getString("commands/eco/permission"));
    }

    @Test
    void adminPermissionsAreOpOnlyAndGroupedUnderAdmin() throws IllegalAccessException {
        ConfigurationSection children = yml.getConfigurationSection("permissions/" + Permissions.ADMIN + "/children");
        assertNotNull(children);
        for (String node : codePermissions()) {
            if (node.startsWith(Permissions.ADMIN + ".")) {
                assertEquals("op", yml.getString("permissions/" + node + "/default"), node);
                assertTrue(children.getBoolean(node), Permissions.ADMIN + " must grant " + node);
            }
        }
        assertEquals("op", yml.getString("permissions/" + Permissions.ADMIN + "/default"));
    }
}
