package fr.helix.spawnerrush.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.core.config.ConfigFile;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Ajout automatique des nouvelles clés de messages.yml sans écraser les personnalisations. */
class ConfigFileTest {

    private static YamlConfiguration yaml(String text) throws InvalidConfigurationException {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(text);
        return y;
    }

    @Test
    void addsOnlyMissingKeysAndKeepsCustomValues() throws Exception {
        YamlConfiguration server = yaml("""
                prefix: "<blue>MY SERVER "
                no-permission: "Custom text kept"
                item:
                  spawner:
                    name: "My name"
                """);
        YamlConfiguration jar = yaml("""
                prefix: "<gold>SR "
                no-permission: "<red>No permission"
                # Shown when a spawner is placed in a disabled world.
                disabled-world-spawner: "<prefix><red>You cannot place spawners in this world."
                item:
                  spawner:
                    name: "<rarity_color><mob> Spawner"
                    lore:
                      - "line 1"
                      - "line 2"
                """);

        int added = ConfigFile.addMissingKeys(server, jar);

        assertEquals(2, added, "disabled-world-spawner and item.spawner.lore");
        assertEquals("<blue>MY SERVER ", server.getString("prefix"), "customisation kept");
        assertEquals("Custom text kept", server.getString("no-permission"), "customisation kept");
        assertEquals("My name", server.getString("item.spawner.name"), "customisation kept");
        assertEquals("<prefix><red>You cannot place spawners in this world.", server.getString("disabled-world-spawner"));
        assertEquals(List.of("line 1", "line 2"), server.getStringList("item.spawner.lore"));
        assertTrue(server.getComments("disabled-world-spawner").stream().anyMatch(c -> c.contains("disabled world")),
                "comment copied with the new key");
        assertEquals(0, ConfigFile.addMissingKeys(server, jar), "second run adds nothing");
    }

    @Test
    void savedFileStillContainsCustomValues() throws Exception {
        YamlConfiguration server = yaml("prefix: \"<blue>MINE \"\n");
        ConfigFile.addMissingKeys(server, yaml("prefix: \"<gold>SR \"\nnew-key: \"hello\"\n"));
        YamlConfiguration reloaded = yaml(server.saveToString());
        assertEquals("<blue>MINE ", reloaded.getString("prefix"));
        assertEquals("hello", reloaded.getString("new-key"));
    }
}
