// SR-Spawners : obtention, production, fusion et vol des spawners, collecteurs automatiques.
// Dépend de SR-Core (base de données) et de SR-Economy (crédit des joueurs). Aucune dépendance inverse.

dependencies {
    compileOnly(project(":spawnerrush-core"))
    compileOnly(project(":spawnerrush-economy"))

    testImplementation(project(":spawnerrush-core"))
    testImplementation(project(":spawnerrush-economy"))
    testImplementation("com.zaxxer:HikariCP:${property("hikariVersion")}")
    testImplementation("org.mariadb.jdbc:mariadb-java-client:${property("mariadbVersion")}")
}
