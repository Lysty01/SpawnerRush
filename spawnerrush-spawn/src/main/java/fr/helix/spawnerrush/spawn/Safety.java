package fr.helix.spawnerrush.spawn;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/** Règles de validité d'une position et de déplacement, isolées pour être testables sans serveur. */
public final class Safety {

    private Safety() {
    }

    /**
     * Une position est sûre si les pieds et la tête du joueur sont dans des blocs traversables, sans lave ni feu,
     * et à l'intérieur des limites de hauteur du monde.
     */
    public static boolean isSafe(int y, int minHeight, int maxHeight, boolean feetPassable, boolean headPassable,
                                 boolean feetDangerous, boolean headDangerous) {
        if (y < minHeight || y + 1 >= maxHeight) {
            return false;
        }
        return feetPassable && headPassable && !feetDangerous && !headDangerous;
    }

    /** Version Bukkit de {@link #isSafe}. */
    public static boolean isSafe(Location location) {
        World world = location.getWorld();
        if (world == null) {
            return false;
        }
        int y = location.getBlockY();
        if (y < world.getMinHeight() || y + 1 >= world.getMaxHeight()) {
            return false;
        }
        Block feet = location.getBlock();
        Block head = feet.getRelative(0, 1, 0);
        return isSafe(y, world.getMinHeight(), world.getMaxHeight(), feet.isPassable(), head.isPassable(),
                dangerous(feet.getType()), dangerous(head.getType()));
    }

    static boolean dangerous(Material type) {
        return type == Material.LAVA || type == Material.FIRE || type == Material.SOUL_FIRE
                || type == Material.CAMPFIRE || type == Material.SOUL_CAMPFIRE || type == Material.MAGMA_BLOCK
                || type == Material.POWDER_SNOW || type == Material.SWEET_BERRY_BUSH || type == Material.WITHER_ROSE
                || type == Material.CACTUS;
    }

    /** Le joueur a-t-il changé de bloc ? (Tourner la tête ne compte pas comme un déplacement.) */
    public static boolean changedBlock(int fromX, int fromY, int fromZ, int toX, int toY, int toZ) {
        return fromX != toX || fromY != toY || fromZ != toZ;
    }
}
