// Shared configuration applied to every plugin module.
// Each subproject produces its own standalone plugin JAR.

subprojects {
    apply(plugin = "java")

    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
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
    }

    // Inject the project version into plugin.yml.
    tasks.named<ProcessResources>("processResources") {
        val props = mapOf("version" to project.version.toString())
        inputs.properties(props)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") { expand(props) }
    }

    tasks.named<Test>("test") {
        useJUnitPlatform()
    }

    // Output: <module>-<version>.jar
    tasks.named<Jar>("jar") {
        archiveBaseName.set(project.name)
    }
}
