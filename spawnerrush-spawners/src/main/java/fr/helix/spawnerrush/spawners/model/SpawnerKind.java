package fr.helix.spawnerrush.spawners.model;

/** Ce qui rend deux spawners vides interchangeables (et donc empilables) : type, rareté et niveau. */
public record SpawnerKind(String mobType, Rarity rarity, int level) {

    public static SpawnerKind of(SpawnerData spawner) {
        return new SpawnerKind(spawner.mobType(), spawner.rarity(), spawner.level());
    }

    @Override
    public String toString() {
        return mobType + " " + rarity + " L" + level;
    }
}
