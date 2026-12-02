package fr.helix.spawnerrush.spawn.api;

import org.bukkit.entity.Player;

/**
 * Point d'intégration pour le futur système Combat Tag (non développé dans cette phase).
 *
 * <p>Un plugin peut interdire /spawn à un joueur (en combat, par exemple) en enregistrant une implémentation :
 * <pre>{@code
 * getServer().getServicesManager().register(SpawnTeleportGuard.class, guard, plugin, ServicePriority.Normal);
 * }</pre>
 * SR-Spawn interroge toutes les implémentations enregistrées au lancement de /spawn, puis à nouveau juste avant
 * la téléportation (le joueur a pu entrer en combat pendant le délai).
 */
public interface SpawnTeleportGuard {

    /**
     * @return null si la téléportation est autorisée, sinon la clé du message à afficher
     *         (par exemple {@code "blocked-combat"}, déjà présent dans messages.yml de SR-Spawn)
     */
    String denyReason(Player player);
}
