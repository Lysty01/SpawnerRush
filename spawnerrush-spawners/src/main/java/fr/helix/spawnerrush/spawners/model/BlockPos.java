package fr.helix.spawnerrush.spawners.model;

import org.bukkit.Location;
import org.bukkit.block.Block;

/** Position d'un bloc, indépendante de Bukkit pour la base et les tests. */
public record BlockPos(String world, int x, int y, int z) {

    public int chunkX() {
        return x >> 4;
    }

    public int chunkZ() {
        return z >> 4;
    }

    public static BlockPos of(Block block) {
        return new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public static BlockPos of(Location location) {
        return new BlockPos(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    @Override
    public String toString() {
        return world + " " + x + " " + y + " " + z;
    }
}
