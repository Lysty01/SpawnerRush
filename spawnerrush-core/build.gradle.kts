// SR-Core : socle commun (configuration, pool MariaDB, services). Aucun gameplay.

dependencies {
    // Fournies à l'exécution par Paper via "libraries" dans plugin.yml.
    compileOnly("com.zaxxer:HikariCP:${property("hikariVersion")}")
    compileOnly("org.mariadb.jdbc:mariadb-java-client:${property("mariadbVersion")}")

    testImplementation("com.zaxxer:HikariCP:${property("hikariVersion")}")
    testImplementation("org.mariadb.jdbc:mariadb-java-client:${property("mariadbVersion")}")
}
