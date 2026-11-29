// Configuration commune à tous les modules (un module = un plugin = un JAR).

// Les tests de plusieurs modules partagent la même base MariaDB de test : ils ne doivent jamais tourner en même temps.
abstract class TestDatabaseLock : BuildService<BuildServiceParameters.None>

val testDatabaseLock = gradle.sharedServices.registerIfAbsent("testDatabaseLock", TestDatabaseLock::class) {
    maxParallelUsages.set(1)
}

subprojects {
    apply(plugin = "java")

    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://repo.extendedclip.com/releases/")
        maven("https://jitpack.io")
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }

    dependencies {
        "compileOnly"("io.papermc.paper:paper-api:${property("paperVersion")}")
        "testImplementation"("io.papermc.paper:paper-api:${property("paperVersion")}")

        "testImplementation"(platform("org.junit:junit-bom:${property("junitVersion")}"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
        options.compilerArgs.add("-Xlint:deprecation")
    }

    // Injecte les versions dans plugin.yml.
    tasks.named<ProcessResources>("processResources") {
        val props = mapOf(
            "version" to project.version.toString(),
            "hikariVersion" to project.property("hikariVersion").toString(),
            "mariadbVersion" to project.property("mariadbVersion").toString(),
        )
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") { expand(props) }
    }

    tasks.named<Test>("test") {
        useJUnitPlatform()
        usesService(testDatabaseLock)
        // Les tests base de données utilisent SR_TEST_DB_URL / SR_TEST_DB_USER / SR_TEST_DB_PASSWORD.
        // L'URL fait partie des entrées : un résultat en cache obtenu sans base n'est jamais réutilisé avec une base.
        inputs.property("testDatabaseUrl", System.getenv("SR_TEST_DB_URL") ?: "none")
        testLogging { events("passed", "skipped", "failed") }
    }

    tasks.named<Jar>("jar") {
        archiveBaseName.set(project.name)
    }
}
