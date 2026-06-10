
plugins {
    application
    java
    id("com.gradleup.shadow") version "9.3.0"
}

repositories {
    mavenCentral()

    maven {
        name = "papermc"
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }

    maven {
        name = "placeholderapi"
        url = uri("https://repo.extendedclip.com/releases/")
    }

    maven {
        name = "jitpack"
        url = uri("https://jitpack.io")
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    compileOnly("me.clip:placeholderapi:2.12.2")
    compileOnly("net.kyori:adventure-text-minimessage:4.17.0")
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1")
    // SQLite driver — shaded and relocated to avoid conflicts with other plugins
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

application {
    mainClass = "me.maybeizen.ZenTPA.ZenTPA"
}

val pluginVersion: String = file("src/main/resources/plugin.yml")
    .readLines()
    .find { it.startsWith("version:") }
    ?.removePrefix("version:")
    ?.trim() ?: "1.0.0"

tasks.shadowJar {
    archiveBaseName.set("ZenTPA")
    archiveClassifier.set("")
    archiveVersion.set(pluginVersion)

    // Relocate the SQLite JDBC driver to avoid classloader conflicts
    relocate("org.sqlite", "me.maybeizen.ZenTPA.libs.sqlite")
    // Ensure JDBC ServiceLoader descriptor is updated after relocation
    mergeServiceFiles()

    manifest {
        attributes["paperweight-mappings-namespace"] = "spigot"
    }
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
