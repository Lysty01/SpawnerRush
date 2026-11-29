package fr.helix.spawnerrush.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Checks that the processed plugin.yml is valid and points to the right main class. */
class PluginDescriptorTest {

    private String readPluginYml() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            assertNotNull(in, "plugin.yml must be on the classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void mainClassMatches() throws IOException {
        String yml = readPluginYml();
        assertEquals(true, yml.contains("main: " + SpawnerRushCore.class.getName()));
    }

    @Test
    void versionIsExpanded() throws IOException {
        assertFalse(readPluginYml().contains("${version}"), "version placeholder must be replaced");
    }
}
