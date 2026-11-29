package fr.helix.spawnerrush.core.database;

import org.bukkit.configuration.ConfigurationSection;

/** Paramètres de connexion MariaDB (section {@code database} de config.yml). */
public record DatabaseSettings(
        String host,
        int port,
        String name,
        String username,
        String password,
        boolean useSsl,
        int maximumPoolSize,
        int minimumIdle,
        long connectionTimeoutMs,
        long maxLifetimeMs) {

    public String jdbcUrl() {
        return "jdbc:mariadb://" + host + ":" + port + "/" + name + "?useSsl=" + useSsl;
    }

    public static DatabaseSettings from(ConfigurationSection section) {
        if (section == null) {
            throw new IllegalArgumentException("Missing 'database' section in config.yml");
        }
        return new DatabaseSettings(
                section.getString("host", "localhost"),
                section.getInt("port", 3306),
                section.getString("name", "spawnerrush"),
                section.getString("username", "spawnerrush"),
                section.getString("password", ""),
                section.getBoolean("use-ssl", false),
                Math.max(1, section.getInt("pool.maximum-size", 10)),
                Math.max(0, section.getInt("pool.minimum-idle", 2)),
                Math.max(250L, section.getLong("pool.connection-timeout-ms", 5000L)),
                Math.max(30_000L, section.getLong("pool.max-lifetime-ms", 1_800_000L)));
    }
}
