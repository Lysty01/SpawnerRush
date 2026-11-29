package fr.helix.spawnerrush.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.core.command.CoreCommand;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Vérifie plugin.yml : classe principale, versions injectées, commandes et permissions. */
class PluginDescriptorTest {

    private YamlConfiguration pluginYml() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be on the classpath");
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    @Test
    void mainClassAndVersions() throws Exception {
        YamlConfiguration yml = pluginYml();
        assertEquals(SpawnerRushCore.class.getName(), yml.getString("main"));
        assertFalse(yml.saveToString().contains("${"), "all placeholders must be expanded");
        List<String> libraries = yml.getStringList("libraries");
        assertTrue(libraries.stream().anyMatch(l -> l.startsWith("com.zaxxer:HikariCP:")));
        assertTrue(libraries.stream().anyMatch(l -> l.startsWith("org.mariadb.jdbc:mariadb-java-client:")));
    }

    @Test
    void commandIsProtectedByDeclaredPermission() throws Exception {
        YamlConfiguration yml = pluginYml();
        assertEquals(CoreCommand.PERMISSION, yml.getString("commands.srcore.permission"));
        ConfigurationSection perm = yml.getConfigurationSection("permissions." + CoreCommand.PERMISSION);
        assertNotNull(perm, "permission must be declared");
        assertEquals("op", perm.getString("default"));
    }
}
