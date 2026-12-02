package fr.helix.spawnerrush.spawners.api;

import fr.helix.spawnerrush.spawners.model.BlockPos;
import java.util.UUID;
import org.bukkit.entity.Player;

/**
 * Point d'intégration pour le futur plugin SR-Factions (non développé dans cette phase).
 *
 * <p>SR-Spawners demande à chaque action la politique enregistrée avec la priorité la plus haute :
 * <pre>{@code
 * getServer().getServicesManager().register(SpawnerAccessPolicy.class, factionsPolicy, plugin, ServicePriority.High);
 * }</pre>
 * La politique par défaut (priorité Lowest) applique config.yml : récupération par le propriétaire, casse libre (vol).
 */
public interface SpawnerAccessPolicy {

    /** Ce joueur peut-il récupérer l'argent d'un spawner ou d'un collecteur appartenant à {@code owner} ? */
    boolean mayClaim(Player player, UUID owner, boolean collector);

    /** Ce joueur peut-il casser (et donc voler) ce spawner ou ce collecteur ? */
    boolean mayBreak(Player player, UUID owner, BlockPos pos, boolean collector);

    /** Ce joueur peut-il poser un spawner ou un collecteur ici ? */
    boolean mayPlace(Player player, BlockPos pos, boolean collector);
}
