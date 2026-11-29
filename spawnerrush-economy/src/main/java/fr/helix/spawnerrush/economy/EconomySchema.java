package fr.helix.spawnerrush.economy;

import fr.helix.spawnerrush.core.database.SchemaMigrator.Migration;
import java.util.List;

/** Schéma MariaDB de SR-Economy. Ne jamais modifier une migration publiée : en ajouter une nouvelle. */
final class EconomySchema {

    static final String MODULE = "economy";

    static final List<Migration> MIGRATIONS = List.of(
            Migration.of(1,
                    "CREATE TABLE IF NOT EXISTS sr_eco_accounts ("
                            + "uuid CHAR(36) NOT NULL PRIMARY KEY,"
                            + "name VARCHAR(16) NOT NULL,"
                            + "balance DECIMAL(19,2) NOT NULL DEFAULT 0,"
                            + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                            + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                            + "CONSTRAINT chk_sr_eco_balance_positive CHECK (balance >= 0),"
                            + "INDEX idx_sr_eco_accounts_name (name),"
                            + "INDEX idx_sr_eco_accounts_balance (balance)"
                            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
                    "CREATE TABLE IF NOT EXISTS sr_eco_transactions ("
                            + "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                            + "type VARCHAR(16) NOT NULL,"
                            + "source_uuid CHAR(36) NULL,"
                            + "target_uuid CHAR(36) NULL,"
                            + "amount DECIMAL(19,2) NOT NULL,"
                            + "source_balance DECIMAL(19,2) NULL,"
                            + "target_balance DECIMAL(19,2) NULL,"
                            + "actor VARCHAR(64) NOT NULL,"
                            + "reason VARCHAR(128) NULL,"
                            + "created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),"
                            + "INDEX idx_sr_eco_tx_source (source_uuid, id),"
                            + "INDEX idx_sr_eco_tx_target (target_uuid, id)"
                            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"));

    private EconomySchema() {
    }
}
