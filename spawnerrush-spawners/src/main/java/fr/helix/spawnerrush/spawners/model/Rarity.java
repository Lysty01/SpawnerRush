package fr.helix.spawnerrush.spawners.model;

/** Les six raretés de spawner. Leurs valeurs (drop, production, couleur) sont dans config.yml. */
public enum Rarity {
    COMMON,
    UNCOMMON,
    RARE,
    EPIC,
    LEGENDARY,
    MYTHIC;

    /** "LEGENDARY" → "Legendary" */
    public String displayName() {
        return name().charAt(0) + name().substring(1).toLowerCase(java.util.Locale.ROOT);
    }
}
