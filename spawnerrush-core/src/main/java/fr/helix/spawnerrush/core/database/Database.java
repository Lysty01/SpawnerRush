package fr.helix.spawnerrush.core.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/**
 * Accès partagé à MariaDB, fourni par SR-Core via le ServicesManager de Bukkit.
 *
 * <pre>{@code
 * Database db = Bukkit.getServicesManager().load(Database.class);
 * }</pre>
 *
 * Préférer {@link #supplyAsync} / {@link #transactionAsync} pour ne pas bloquer le thread principal.
 */
public interface Database {

    /** Emprunte une connexion au pool. À fermer avec try-with-resources. */
    Connection getConnection() throws SQLException;

    /** Exécuteur dédié aux requêtes (hors du thread principal). */
    Executor executor();

    /** Statistiques du pool. */
    PoolStats stats();

    /** Exécute du code avec une connexion (bloquant). */
    default <T> T withConnection(SqlFunction<T> work) throws SQLException {
        try (Connection connection = getConnection()) {
            return work.apply(connection);
        }
    }

    /** Exécute du code dans une transaction : commit si tout réussit, rollback sinon (bloquant). */
    default <T> T inTransaction(SqlFunction<T> work) throws SQLException {
        try (Connection connection = getConnection()) {
            boolean previous = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(previous);
            }
        }
    }

    /** Version asynchrone de {@link #withConnection}. */
    default <T> CompletableFuture<T> supplyAsync(SqlFunction<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return withConnection(work);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor());
    }

    /** Version asynchrone de {@link #inTransaction}. */
    default <T> CompletableFuture<T> transactionAsync(SqlFunction<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return inTransaction(work);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor());
    }

    /** Instantané de l'état du pool. */
    record PoolStats(int active, int idle, int total, int waiting) {
    }
}
