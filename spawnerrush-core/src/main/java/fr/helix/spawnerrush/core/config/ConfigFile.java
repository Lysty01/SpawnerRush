package fr.helix.spawnerrush.core.config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Fichier YAML d'un plugin : copié depuis le JAR au premier lancement,
 * avec les valeurs du JAR comme valeurs par défaut pour les clés manquantes.
 *
 * <p>Avec {@code addMissingKeys}, les nouvelles clés du JAR (ajoutées par une mise à jour) sont écrites dans le
 * fichier existant, sans jamais modifier les valeurs déjà présentes (personnalisations conservées).
 * Utilisé pour messages.yml ; pas pour config.yml, où un administrateur peut volontairement retirer des entrées.
 */
public final class ConfigFile {

    private final JavaPlugin plugin;
    private final String name;
    private final File file;
    private final boolean addMissingKeys;
    private volatile YamlConfiguration config;

    public ConfigFile(JavaPlugin plugin, String name) {
        this(plugin, name, false);
    }

    public ConfigFile(JavaPlugin plugin, String name, boolean addMissingKeys) {
        this.plugin = plugin;
        this.name = name;
        this.file = new File(plugin.getDataFolder(), name);
        this.addMissingKeys = addMissingKeys;
        reload();
    }

    public void reload() {
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        try (InputStream in = plugin.getResource(name)) {
            if (in != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(in, StandardCharsets.UTF_8));
                if (addMissingKeys) {
                    int added = addMissingKeys(loaded, defaults);
                    if (added > 0) {
                        loaded.save(file);
                        plugin.getLogger().info("Added " + added + " new key(s) to " + name + " (existing values kept).");
                    }
                }
                loaded.setDefaults(defaults);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not update " + name + ": " + e.getMessage());
        }
        this.config = loaded;
    }

    /**
     * Copie dans {@code target} les valeurs de {@code defaults} absentes de {@code target}, avec leurs commentaires.
     * Les valeurs déjà présentes ne sont jamais modifiées.
     *
     * @return nombre de clés ajoutées
     */
    public static int addMissingKeys(YamlConfiguration target, ConfigurationSection defaults) {
        int added = 0;
        for (String key : defaults.getKeys(true)) {
            if (defaults.isConfigurationSection(key) || target.isSet(key)) {
                continue;
            }
            target.set(key, defaults.get(key));
            if (defaults instanceof YamlConfiguration yaml && !yaml.getComments(key).isEmpty()) {
                target.setComments(key, yaml.getComments(key));
            }
            added++;
        }
        return added;
    }

    public FileConfiguration get() {
        return config;
    }
}
