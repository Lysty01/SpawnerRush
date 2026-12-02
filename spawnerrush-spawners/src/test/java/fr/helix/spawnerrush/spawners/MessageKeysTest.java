package fr.helix.spawnerrush.spawners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.TreeSet;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Toutes les clés de message utilisées par SR-Spawners existent dans son messages.yml. */
class MessageKeysTest {

    @Test
    void everyUsedKeyExists() throws Exception {
        TreeSet<String> used = MessageKeys.usedKeys();
        assertTrue(used.containsAll(List.of("disabled-world-spawner", "disabled-world-collector", "claimed",
                "usage-spawner", "usage-collector", "menu.spawner.claim", "item.spawner.lore")), "scanner sanity check: " + used);
        assertEquals(List.of(), MessageKeys.missing(used, MessageKeys.bundledMessages()));
    }

    /** Régression : le texte demandé par le fondateur, avec le préfixe SR habituel. */
    @Test
    void disabledWorldMessagesMatchTheSpecification() throws Exception {
        YamlConfiguration messages = MessageKeys.bundledMessages();
        assertEquals("<prefix><red>You cannot place spawners in this world.", messages.getString("disabled-world-spawner"));
        assertEquals("<prefix><red>You cannot place collectors in this world.", messages.getString("disabled-world-collector"));
        assertFalse(messages.isSet("disabled-world"), "old shared key removed");
    }
}
