package fr.helix.spawnerrush.core.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Fichier YAML d'un plugin : copié depuis le JAR au premier lancement,
 * avec les valeurs du JAR comme valeurs par défaut pour les clés manquantes.
 */
public final class ConfigFile {

    private final JavaPlugin plugin;
    private final String name;
    private final File file;
    private volatile YamlConfiguration config;

    public ConfigFile(JavaPlugin plugin, String name) {
        this.plugin = plugin;
        this.name = name;
        this.file = new File(plugin.getDataFolder(), name);
        reload();
    }

    public void reload() {
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        try (InputStream defaults = plugin.getResource(name)) {
            if (defaults != null) {
                loaded.setDefaults(YamlConfiguration.loadConfiguration(
                        new InputStreamReader(defaults, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not read default " + name + ": " + e.getMessage());
        }
        this.config = loaded;
    }

    public FileConfiguration get() {
        return config;
    }
}
