package fr.helix.spawnerrush.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.economy.model.TransactionType;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Toutes les clés de message utilisées par SR-Economy existent dans son messages.yml. */
class MessageKeysTest {

    @Test
    void everyUsedKeyExists() throws Exception {
        TreeSet<String> used = MessageKeys.usedKeys();
        assertTrue(used.containsAll(List.of("balance-self", "pay-sent", "pay-received", "baltop-entry", "history-entry-in", "history-entry-out", "history-entry-set")),
                "scanner sanity check: " + used);
        // Clés construites dynamiquement dans le code
        for (String sub : new String[] {"give", "take", "set", "reset"}) {
            used.add("eco-" + sub);
        }
        for (TransactionType type : TransactionType.values()) {
            used.add("history-types." + type.name());
        }
        assertEquals(List.of(), MessageKeys.missing(used, MessageKeys.bundledMessages()));
    }
}
