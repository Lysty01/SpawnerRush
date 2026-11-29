package fr.helix.spawnerrush.core.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.List;

/**
 * Migrations de schéma versionnées, par module.
 * La version appliquée de chaque module est stockée dans {@code sr_schema_versions}.
 */
public final class SchemaMigrator {

    /** Une version du schéma : instructions SQL exécutées dans l'ordre. */
    public record Migration(int version, List<String> statements) {
        public static Migration of(int version, String... statements) {
            return new Migration(version, List.of(statements));
        }
    }

    private SchemaMigrator() {
    }

    /**
     * Applique les migrations manquantes du module.
     *
     * @return la version du schéma après migration
     */
    public static int migrate(Database database, String module, List<Migration> migrations) throws SQLException {
        try (Connection connection = database.getConnection()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE IF NOT EXISTS sr_schema_versions ("
                        + "module VARCHAR(64) NOT NULL PRIMARY KEY,"
                        + "version INT NOT NULL,"
                        + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP"
                        + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            }
            int current = currentVersion(connection, module);
            List<Migration> pending = migrations.stream()
                    .filter(m -> m.version() > current)
                    .sorted(Comparator.comparingInt(Migration::version))
                    .toList();
            int version = current;
            for (Migration migration : pending) {
                try (Statement statement = connection.createStatement()) {
                    for (String sql : migration.statements()) {
                        statement.execute(sql);
                    }
                }
                version = migration.version();
                try (PreparedStatement ps = connection.prepareStatement(
                        "INSERT INTO sr_schema_versions (module, version) VALUES (?, ?) "
                                + "ON DUPLICATE KEY UPDATE version = VALUES(version)")) {
                    ps.setString(1, module);
                    ps.setInt(2, version);
                    ps.executeUpdate();
                }
            }
            return version;
        }
    }

    private static int currentVersion(Connection connection, String module) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT version FROM sr_schema_versions WHERE module = ?")) {
            ps.setString(1, module);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }
}
