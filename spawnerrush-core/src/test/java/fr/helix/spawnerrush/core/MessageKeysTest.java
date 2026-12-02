package fr.helix.spawnerrush.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Toutes les clés de message utilisées par SR-Core existent dans son messages.yml. */
class MessageKeysTest {

    @Test
    void everyUsedKeyExists() throws Exception {
        TreeSet<String> used = MessageKeys.usedKeys();
        assertTrue(used.containsAll(List.of("no-permission", "usage", "reloaded", "status-ok", "status-down")),
                "scanner sanity check: " + used);
        assertEquals(List.of(), MessageKeys.missing(used, MessageKeys.bundledMessages()));
    }
}
