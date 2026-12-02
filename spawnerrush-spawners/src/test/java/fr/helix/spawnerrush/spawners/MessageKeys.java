package fr.helix.spawnerrush.spawners;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Outil de test : retrouve dans le code source les clés de messages utilisées et vérifie qu'elles existent
 * dans le messages.yml du JAR. Copié tel quel dans les tests de chaque plugin.
 *
 * <p>Clés détectées : 2e argument (ou branches d'un ternaire) de {@code send(...)}, 1er argument littéral de
 * {@code get(...)}, {@code raw(...)}, {@code rawList(...)}, {@code lines(...)}, et tout littéral {@code "menu.…"} ou
 * {@code "item.…"}. Les clés construites dynamiquement doivent être listées à part par le test appelant.
 */
public final class MessageKeys {

    private static final Pattern KEY = Pattern.compile("\"([a-z][a-z0-9]*(?:[.\\-][a-z0-9]+)*)\"");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\b(?:value|v)\\(\\s*\"[^\"]*\"");
    private static final Pattern FIRST_ARG =
            // Uniquement les lectures de messages : messages.get(...)/messages().get(...), raw, rawList, lines.
            // Les map.get("uuid") ou query.get("page") ne sont pas des clés de message.
            Pattern.compile("(?:messages(?:\\(\\))?\\.(?:get|raw|rawList)|\\.(?:raw|rawList|lines))\\(\\s*\"([a-z][a-z0-9.\\-]*[a-z0-9])\"\\s*[,)]");
    private static final Pattern KEY_VARIABLE = Pattern.compile("\\bkey\\s*=\\s*\"([a-z][a-z0-9.\\-]*[a-z0-9])\"\\s*;");
    private static final Pattern MENU_OR_ITEM = Pattern.compile("\"((?:menu|item)\\.[a-z0-9.\\-]+)\"");

    private MessageKeys() {
    }

    /** Clés utilisées dans {@code src/main/java} du module courant. */
    public static TreeSet<String> usedKeys() throws IOException {
        TreeSet<String> keys = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String code = Files.readString(file, StandardCharsets.UTF_8);
                collectSendKeys(code, keys);
                Matcher first = FIRST_ARG.matcher(code);
                while (first.find()) {
                    keys.add(first.group(1));
                }
                Matcher variable = KEY_VARIABLE.matcher(code);
                while (variable.find()) {
                    keys.add(variable.group(1));
                }
                Matcher menu = MENU_OR_ITEM.matcher(code);
                while (menu.find()) {
                    keys.add(menu.group(1));
                }
            }
        }
        return keys;
    }

    /** Dans chaque appel send(...) : tous les littéraux de clé, sauf les noms de placeholders value("x", ...). */
    private static void collectSendKeys(String code, TreeSet<String> keys) {
        int index = 0;
        while ((index = code.indexOf("send(", index)) >= 0) {
            int end = code.indexOf(';', index);
            String call = code.substring(index, end < 0 ? code.length() : end);
            String withoutPlaceholderNames = PLACEHOLDER.matcher(call).replaceAll("");
            // Le 1er argument est le destinataire : on ne regarde qu'après la 1re virgule.
            int comma = withoutPlaceholderNames.indexOf(',');
            if (comma >= 0) {
                Matcher m = KEY.matcher(withoutPlaceholderNames.substring(comma));
                while (m.find()) {
                    keys.add(m.group(1));
                }
            }
            index += 5;
        }
    }

    /** messages.yml du JAR (ressource de test = ressource principale du module). */
    public static YamlConfiguration bundledMessages() throws Exception {
        try (InputStream in = MessageKeys.class.getClassLoader().getResourceAsStream("messages.yml")) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return yaml;
        }
    }

    /** Clés absentes de messages.yml. */
    public static List<String> missing(Iterable<String> keys, YamlConfiguration messages) {
        List<String> missing = new ArrayList<>();
        for (String key : keys) {
            if (!messages.isSet(key)) {
                missing.add(key);
            }
        }
        return missing;
    }
}
