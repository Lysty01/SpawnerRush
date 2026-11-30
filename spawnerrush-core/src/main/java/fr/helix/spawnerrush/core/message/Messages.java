package fr.helix.spawnerrush.core.message;

import fr.helix.spawnerrush.core.config.ConfigFile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Messages en jeu d'un plugin, lus depuis son messages.yml au format MiniMessage.
 * La balise {@code <prefix>} est remplacée par la clé {@code prefix}. Un message vide n'est pas envoyé.
 */
public final class Messages {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final ConfigFile file;

    public Messages(JavaPlugin plugin) {
        this.file = new ConfigFile(plugin, "messages.yml", true); // nouvelles clés ajoutées automatiquement
    }

    public void reload() {
        file.reload();
    }

    /** Texte du message : fichier du serveur, sinon valeur du JAR, sinon un avertissement visible. */
    public String raw(String key) {
        String value = file.get().getString(key); // sans valeur par défaut explicite : consulte les valeurs du JAR
        return value != null ? value : "<red>Missing message: " + key;
    }

    /** Message sur plusieurs lignes (liste YAML), par exemple la description d'un objet. */
    public java.util.List<String> rawList(String key) {
        return file.get().getStringList(key);
    }

    /** Lit un texte MiniMessage quelconque avec la balise {@code <prefix>} et les placeholders donnés. */
    public Component parse(String raw, TagResolver... placeholders) {
        TagResolver prefix = Placeholder.parsed("prefix", file.get().getString("prefix", ""));
        return MINI.deserialize(raw, TagResolver.resolver(prefix, TagResolver.resolver(placeholders)));
    }

    public Component get(String key, TagResolver... placeholders) {
        TagResolver prefix = Placeholder.parsed("prefix", file.get().getString("prefix", ""));
        return MINI.deserialize(raw(key), TagResolver.resolver(prefix, TagResolver.resolver(placeholders)));
    }

    public void send(CommandSender to, String key, TagResolver... placeholders) {
        if (raw(key).isEmpty()) {
            return;
        }
        to.sendMessage(get(key, placeholders));
    }

    /** Placeholder texte brut (non interprété), pour les valeurs venant des joueurs. */
    public static TagResolver value(String key, Object value) {
        return Placeholder.unparsed(key, String.valueOf(value));
    }
}
