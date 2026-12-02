// SR-Spawn : /spawn avec délai, renvoi au spawn quand la position d'un joueur n'est plus valide.
// Complète Multiverse-Core (première connexion, réapparition) sans le remplacer. Dépend de SR-Core (configuration, messages).

dependencies {
    compileOnly(project(":spawnerrush-core"))
    testImplementation(project(":spawnerrush-core"))
}
