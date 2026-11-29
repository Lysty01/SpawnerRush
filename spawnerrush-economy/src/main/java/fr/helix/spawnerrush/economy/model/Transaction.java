package fr.helix.spawnerrush.economy.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Ligne de l'historique. {@code source} perd l'argent, {@code target} le reçoit.
 * Pour ADMIN_SET, {@code amount} est le nouveau solde de {@code target}.
 */
public record Transaction(
        long id,
        TransactionType type,
        UUID source,
        String sourceName,
        UUID target,
        String targetName,
        BigDecimal amount,
        String actor,
        String reason,
        Instant createdAt) {
}
