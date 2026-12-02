package fr.helix.spawnerrush.spawners;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Calculs de production et règles de drop, sans état ni Bukkit (testables seuls). */
public final class Production {

    /** Précision interne de l'argent stocké dans les spawners et collecteurs. */
    public static final int SCALE = 6;
    private static final BigDecimal MS_PER_MINUTE = BigDecimal.valueOf(60_000);

    private Production() {
    }

    /**
     * Argent produit entre {@code fromMs} et {@code toMs} à {@code perMinute}.
     * Un retour en arrière de l'horloge ne produit rien (jamais de montant négatif).
     */
    public static BigDecimal produced(BigDecimal perMinute, long fromMs, long toMs) {
        long elapsed = Math.max(0, toMs - fromMs);
        if (elapsed == 0 || perMinute.signum() <= 0) {
            return BigDecimal.ZERO.setScale(SCALE);
        }
        return perMinute.multiply(BigDecimal.valueOf(elapsed)).divide(MS_PER_MINUTE, SCALE, RoundingMode.DOWN);
    }

    /** Ajoute en respectant la limite technique {@code max}. */
    public static BigDecimal capped(BigDecimal current, BigDecimal add, BigDecimal max) {
        return current.add(add).min(max).setScale(SCALE, RoundingMode.DOWN);
    }

    /** Partie récupérable (centimes entiers, arrondi vers le bas) ; le reste reste stocké. */
    public static BigDecimal claimable(BigDecimal stored) {
        return stored.setScale(2, RoundingMode.DOWN);
    }

    /**
     * Un mob tué donne-t-il un spawner ? Si oui, il en donne exactement un (100 %, décision définitive du 2026-12-02).
     * Le mob doit être configuré, puis :
     * boss → {@code special.bosses.enabled} ; raid → {@code special.raid.enabled} ;
     * Trial Spawner → {@code special.trial-spawner.enabled} ; sinon la raison d'apparition doit être autorisée.
     */
    public static boolean eligible(SpawnersSettings settings, String mobType, String spawnReason) {
        if (!settings.dropsSpawner(mobType)) {
            return false;
        }
        if (settings.isBoss(mobType)) {
            return settings.bossesEnabled();
        }
        return switch (spawnReason) {
            case "RAID" -> settings.raidEnabled();
            case "TRIAL_SPAWNER" -> settings.trialSpawnerEnabled();
            default -> settings.allowedSpawnReasons().contains(spawnReason);
        };
    }
}
