package fr.helix.spawnerrush.spawners.model;

/** État d'un spawner ou d'un collecteur en base. */
public enum ObjectState {
    /** Sous forme d'objet (inventaire, sol…) : pas de production. */
    ITEM,
    /** Posé dans le monde : production active. */
    PLACED,
    /** Consommé par une fusion (spawners uniquement). Définitif. */
    MERGED
}
