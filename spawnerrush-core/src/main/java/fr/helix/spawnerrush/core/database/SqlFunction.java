package fr.helix.spawnerrush.core.database;

import java.sql.Connection;
import java.sql.SQLException;

/** Code SQL exécuté avec une connexion du pool. */
@FunctionalInterface
public interface SqlFunction<T> {
    T apply(Connection connection) throws SQLException;
}
