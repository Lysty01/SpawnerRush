package fr.helix.spawnerrush.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.core.database.HikariDatabase;
import fr.helix.spawnerrush.core.database.SchemaMigrator;
import fr.helix.spawnerrush.core.database.SchemaMigrator.Migration;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pool, transactions et migrations contre une vraie base MariaDB. */
class DatabaseTest {

    private HikariDatabase db;

    @BeforeEach
    void setUp() throws SQLException {
        db = TestDatabase.open();
        db.withConnection(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("DROP TABLE IF EXISTS sr_test_items");
                s.execute("DELETE FROM sr_schema_versions WHERE module = 'test'");
            } catch (SQLException ignored) {
                // sr_schema_versions n'existe pas encore
            }
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    @Test
    void pingAndStats() {
        assertTrue(db.ping());
        assertTrue(db.stats().total() >= 1);
    }

    @Test
    void migrationsAreAppliedOnceAndInOrder() throws SQLException {
        List<Migration> v1 = List.of(Migration.of(1,
                "CREATE TABLE sr_test_items (id INT PRIMARY KEY, label VARCHAR(32)) ENGINE=InnoDB"));
        assertEquals(1, SchemaMigrator.migrate(db, "test", v1));
        // Relancer ne refait rien
        assertEquals(1, SchemaMigrator.migrate(db, "test", v1));

        List<Migration> v2 = List.of(v1.get(0), Migration.of(2, "ALTER TABLE sr_test_items ADD COLUMN qty INT NOT NULL DEFAULT 0"));
        assertEquals(2, SchemaMigrator.migrate(db, "test", v2));
        db.withConnection(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("INSERT INTO sr_test_items (id, label, qty) VALUES (1, 'a', 5)");
            }
            return null;
        });
    }

    @Test
    void transactionRollsBackOnError() throws SQLException {
        SchemaMigrator.migrate(db, "test", List.of(Migration.of(1,
                "CREATE TABLE sr_test_items (id INT PRIMARY KEY, label VARCHAR(32)) ENGINE=InnoDB")));

        assertThrows(SQLException.class, () -> db.inTransaction(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("INSERT INTO sr_test_items VALUES (1, 'kept?')");
                s.execute("INSERT INTO sr_test_items VALUES (1, 'duplicate key')");
            }
            return null;
        }));

        int count = db.withConnection(c -> {
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM sr_test_items")) {
                rs.next();
                return rs.getInt(1);
            }
        });
        assertEquals(0, count, "first insert must be rolled back");
    }

    @Test
    void asyncRunsOffCallerThread() {
        Thread caller = Thread.currentThread();
        Thread worker = db.supplyAsync(c -> Thread.currentThread()).join();
        assertTrue(worker != caller && worker.getName().startsWith("SpawnerRush-DB-"));
    }
}
