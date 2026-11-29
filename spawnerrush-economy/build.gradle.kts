// SR-Economy : comptes, soldes, transactions, Vault et PlaceholderAPI.

dependencies {
    compileOnly(project(":spawnerrush-core"))
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultVersion")}") { isTransitive = false }
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") { isTransitive = false }

    testImplementation(project(":spawnerrush-core"))
    testImplementation("com.zaxxer:HikariCP:${property("hikariVersion")}")
    testImplementation("org.mariadb.jdbc:mariadb-java-client:${property("mariadbVersion")}")
    testImplementation("com.github.MilkBowl:VaultAPI:${property("vaultVersion")}") { isTransitive = false }
}
