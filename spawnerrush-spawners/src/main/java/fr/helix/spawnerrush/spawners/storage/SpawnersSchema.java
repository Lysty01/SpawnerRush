package fr.helix.spawnerrush.spawners.storage;

import fr.helix.spawnerrush.core.database.SchemaMigrator.Migration;
import java.util.List;

/** Schéma MariaDB de SR-Spawners. Ne jamais modifier une migration publiée : en ajouter une nouvelle. */
public final class SpawnersSchema {

    public static final String MODULE = "spawners";

    public static final List<Migration> MIGRATIONS = List.of(
            Migration.of(1,
                    "CREATE TABLE IF NOT EXISTS sr_spawners ("
                            + "id CHAR(36) NOT NULL PRIMARY KEY,"
                            + "mob_type VARCHAR(48) NOT NULL,"
                            + "rarity VARCHAR(16) NOT NULL,"
                            + "level INT NOT NULL,"
                            + "owner_uuid CHAR(36) NULL,"
                            + "owner_name VARCHAR(16) NULL,"
                            + "state VARCHAR(8) NOT NULL,"
                            + "world VARCHAR(64) NULL, x INT NULL, y INT NULL, z INT NULL,"
                            + "chunk_x INT NULL, chunk_z INT NULL,"
                            + "stored DECIMAL(30,6) NOT NULL DEFAULT 0,"
                            + "last_update BIGINT NOT NULL,"
                            + "collector_id CHAR(36) NULL,"
                            + "merged_into CHAR(36) NULL,"
                            + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                            + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                            + "CONSTRAINT chk_sr_spawners_stored CHECK (stored >= 0),"
                            + "CONSTRAINT chk_sr_spawners_level CHECK (level >= 1),"
                            + "UNIQUE KEY uk_sr_spawners_pos (world, x, y, z),"
                            + "INDEX idx_sr_spawners_chunk (world, chunk_x, chunk_z),"
                            + "INDEX idx_sr_spawners_owner (owner_uuid),"
                            + "INDEX idx_sr_spawners_collector (collector_id)"
                            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
                    "CREATE TABLE IF NOT EXISTS sr_collectors ("
                            + "id CHAR(36) NOT NULL PRIMARY KEY,"
                            + "owner_uuid CHAR(36) NULL,"
                            + "owner_name VARCHAR(16) NULL,"
                            + "state VARCHAR(8) NOT NULL,"
                            + "world VARCHAR(64) NULL, x INT NULL, y INT NULL, z INT NULL,"
                            + "chunk_x INT NULL, chunk_z INT NULL,"
                            + "stored DECIMAL(30,6) NOT NULL DEFAULT 0,"
                            + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                            + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                            + "CONSTRAINT chk_sr_collectors_stored CHECK (stored >= 0),"
                            + "UNIQUE KEY uk_sr_collectors_pos (world, x, y, z),"
                            + "UNIQUE KEY uk_sr_collectors_chunk (world, chunk_x, chunk_z),"
                            + "INDEX idx_sr_collectors_owner (owner_uuid)"
                            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
                    "CREATE TABLE IF NOT EXISTS sr_spawner_events ("
                            + "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                            + "object_type VARCHAR(10) NOT NULL,"
                            + "object_id CHAR(36) NOT NULL,"
                            + "action VARCHAR(24) NOT NULL,"
                            + "actor VARCHAR(64) NOT NULL,"
                            + "world VARCHAR(64) NULL, x INT NULL, y INT NULL, z INT NULL,"
                            + "amount DECIMAL(30,6) NULL,"
                            + "details VARCHAR(255) NULL,"
                            + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),"
                            + "INDEX idx_sr_spawner_events_object (object_id, id)"
                            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"),
            // v2 : spawners vides empilables (état STACKED). Les lignes existantes ne changent pas.
            Migration.of(2,
                    "CREATE INDEX IF NOT EXISTS idx_sr_spawners_stack ON sr_spawners (state, mob_type, rarity, level)"));

    private SpawnersSchema() {
    }
}
