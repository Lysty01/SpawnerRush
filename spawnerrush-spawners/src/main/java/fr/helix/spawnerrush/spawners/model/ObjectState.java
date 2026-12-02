package fr.helix.spawnerrush.spawners.model;

/** État d'un spawner ou d'un collecteur en base. */
public enum ObjectState {
    /** Objet unique (identifiant dans l'objet) : spawner qui contient de l'argent, ou ancien objet. Pas de production. */
    ITEM,
    /**
     * Spawner vide sous forme d'objet empilable (spawners uniquement). L'objet ne porte pas d'identifiant :
     * il représente « un spawner de ce type, rareté et niveau » de la réserve. Poser ou fusionner un tel objet
     * consomme une ligne STACKED de la base : un objet dupliqué ne peut donc pas créer plus de spawners qu'il n'en existe.
     */
    STACKED,
    /** Posé dans le monde : production active. */
    PLACED,
    /** Consommé par une fusion (spawners uniquement). Définitif. */
    MERGED
}
