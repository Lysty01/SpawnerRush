package fr.helix.spawnerrush.core.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/** Implémentation de {@link Database} : pool HikariCP + exécuteur dédié. */
public final class HikariDatabase implements Database, AutoCloseable {

    private final HikariDataSource dataSource;
    private final ExecutorService executor;
    private final Logger logger;

    /** Ouvre le pool. Échoue immédiatement si MariaDB est injoignable. */
    public HikariDatabase(DatabaseSettings settings, Logger logger) {
        this(settings.jdbcUrl(), settings.username(), settings.password(), settings.maximumPoolSize(),
                settings.minimumIdle(), settings.connectionTimeoutMs(), settings.maxLifetimeMs(), logger);
    }

    public HikariDatabase(String jdbcUrl, String username, String password, int maxPoolSize, int minIdle,
                          long connectionTimeoutMs, long maxLifetimeMs, Logger logger) {
        this.logger = logger;
        HikariConfig config = new HikariConfig();
        config.setPoolName("SpawnerRush-Pool");
        config.setDriverClassName("org.mariadb.jdbc.Driver");
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(maxPoolSize);
        config.setMinimumIdle(Math.min(minIdle, maxPoolSize));
        config.setConnectionTimeout(connectionTimeoutMs);
        config.setMaxLifetime(maxLifetimeMs);
        this.dataSource = new HikariDataSource(config);

        AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(maxPoolSize, runnable -> {
            Thread thread = new Thread(runnable, "SpawnerRush-DB-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public ExecutorService executor() {
        return executor;
    }

    @Override
    public PoolStats stats() {
        HikariPoolMXBean pool = dataSource.getHikariPoolMXBean();
        if (pool == null) {
            return new PoolStats(0, 0, 0, 0);
        }
        return new PoolStats(pool.getActiveConnections(), pool.getIdleConnections(),
                pool.getTotalConnections(), pool.getThreadsAwaitingConnection());
    }

    /** Vérifie que la base répond. */
    public boolean ping() {
        try (Connection connection = getConnection()) {
            return connection.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    /** Termine les requêtes en cours (10 s max) puis ferme le pool. */
    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                logger.warning("Database tasks still running after 10s, forcing shutdown.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        dataSource.close();
    }
}
