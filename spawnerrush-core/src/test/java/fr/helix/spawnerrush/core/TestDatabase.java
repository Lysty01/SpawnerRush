package fr.helix.spawnerrush.core;

import fr.helix.spawnerrush.core.database.HikariDatabase;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assumptions;

/**
 * Base MariaDB de test, configurée par variables d'environnement :
 * SR_TEST_DB_URL (ex. jdbc:mariadb://127.0.0.1:3306/spawnerrush_test), SR_TEST_DB_USER, SR_TEST_DB_PASSWORD.
 * Sans SR_TEST_DB_URL, les tests base de données sont ignorés.
 */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static HikariDatabase open() {
        String url = System.getenv("SR_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "SR_TEST_DB_URL not set, skipping database test");
        return new HikariDatabase(url, env("SR_TEST_DB_USER", "root"), env("SR_TEST_DB_PASSWORD", ""),
                10, 1, 5000, 1_800_000, Logger.getLogger("test"));
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null ? fallback : value;
    }
}
