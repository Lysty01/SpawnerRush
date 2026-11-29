package fr.helix.spawnerrush.economy.model;

/** Type d'opération enregistré dans l'historique. */
public enum TransactionType {
    /** Solde initial à la création du compte. */
    INITIAL,
    /** /pay entre deux joueurs. */
    PAY,
    /** Dépôt fait par un autre plugin via Vault. */
    VAULT_DEPOSIT,
    /** Retrait fait par un autre plugin via Vault. */
    VAULT_WITHDRAW,
    /** /eco give */
    ADMIN_GIVE,
    /** /eco take */
    ADMIN_TAKE,
    /** /eco set et /eco reset */
    ADMIN_SET,
    /** Argent récupéré sur un spawner (SR-Spawners). */
    SPAWNER_CLAIM,
    /** Argent récupéré sur un collecteur (SR-Spawners). */
    COLLECTOR_CLAIM
}
