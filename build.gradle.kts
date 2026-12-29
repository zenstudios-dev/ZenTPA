import java.io.DataInputStream
import java.util.zip.ZipFile

plugins {
  java
  jacoco
  id("com.diffplug.spotless") version "8.12.0"
  id("com.gradleup.shadow") version "9.6.1"
}

providers.gradleProperty("buildOutput").orNull?.let { layout.buildDirectory.set(file(it)) }

group = "com.zenstudios"

version = "2.0.0-alpha.1" // x-release-please-version

val paperApiVersion = providers.gradleProperty("paperApiVersion").getOrElse("1.21-R0.1-SNAPSHOT")
val zenLibVersion = providers.gradleProperty("zenLibVersion").getOrElse("0.1.0-SNAPSHOT")
val buildJava =
    providers
        .gradleProperty("buildJava")
        .orElse(providers.gradleProperty("apiJava"))
        .getOrElse("21")
        .toInt()

repositories {
  mavenCentral()
  maven("https://repo.papermc.io/repository/maven-public/")
  maven("https://repo.extendedclip.com/releases/")
  maven("https://maven.enginehub.org/repo/")
  maven("https://jitpack.io")
  mavenLocal()
}

dependencies {
  compileOnly("io.papermc.paper:paper-api:$paperApiVersion")
  compileOnly("com.zenstudios:zenlib:$zenLibVersion")
  compileOnly("me.clip:placeholderapi:2.12.2")

  implementation("org.xerial:sqlite-jdbc:3.47.1.0") {
    exclude(group = "org.slf4j", module = "slf4j-api")
  }

  testImplementation("io.papermc.paper:paper-api:$paperApiVersion")
  testImplementation("com.zenstudios:zenlib:$zenLibVersion")
  testImplementation("me.clip:placeholderapi:2.12.2")
  testImplementation(platform("org.junit:junit-bom:5.14.5"))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testImplementation("org.mockito:mockito-core:5.25.0")
  testImplementation("com.tngtech.archunit:archunit:1.4.1")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
  testRuntimeOnly("org.slf4j:slf4j-simple:2.0.16")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(buildJava)) }

tasks.withType<JavaCompile>().configureEach {
  options.release.set(21)
  options.encoding = "UTF-8"
  options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test { useJUnitPlatform() }

tasks.processResources {
  val props = mapOf("version" to project.version.toString())
  inputs.properties(props)
  filteringCharset = "UTF-8"
  filesMatching("paper-plugin.yml") { expand(props) }
}

tasks.jar { archiveClassifier.set("plain") }

tasks.shadowJar {
  archiveBaseName.set("ZenTPA")
  archiveClassifier.set("")
  archiveVersion.set(project.version.toString())
  mergeServiceFiles()
}

tasks.withType<AbstractArchiveTask>().configureEach {
  isPreserveFileTimestamps = false
  isReproducibleFileOrder = true
}

val verifyPluginJar =
    tasks.register("verifyPluginJar") {
      dependsOn(tasks.shadowJar)
      inputs.file(tasks.shadowJar.flatMap { it.archiveFile })
      doLast {
        ZipFile(tasks.shadowJar.get().archiveFile.get().asFile).use { jar ->
          check(jar.getEntry("plugin.yml") == null) { "Legacy plugin.yml must not be packaged" }
          val metadata =
              jar.getInputStream(jar.getEntry("paper-plugin.yml")).bufferedReader().use {
                it.readText()
              }
          check(metadata.contains("version: \"${project.version}\"")) { "Incorrect plugin version" }
          check(metadata.contains("api-version: \"1.21\"")) { "Incorrect api-version" }
          check(metadata.contains("folia-supported: true")) { "Missing Folia opt-in" }
          check(metadata.contains("ZenLib:") && metadata.contains("required: true")) {
            "Missing required ZenLib dependency"
          }
          check(jar.entries().asSequence().none { it.name.startsWith("com/zenstudios/zenlib/") }) {
            "ZenLib must not be shaded into ZenTPA"
          }
          check(jar.entries().asSequence().none { it.name.startsWith("io/papermc/") }) {
            "Paper API must not be shaded into ZenTPA"
          }
          check(jar.getEntry("org/sqlite/JDBC.class") != null) { "SQLite driver missing" }
          jar.entries()
              .asSequence()
              .filter { it.name.startsWith("com/zenstudios/zentpa/") && it.name.endsWith(".class") }
              .forEach {
                jar.getInputStream(it).use { stream ->
                  val data = DataInputStream(stream)
                  check(data.readInt() == 0xCAFEBABE.toInt())
                  data.readUnsignedShort()
                  check(data.readUnsignedShort() == 65) { "Plugin must target Java 21: ${it.name}" }
                }
              }
        }
      }
    }

tasks.check { dependsOn(verifyPluginJar) }

tasks.build { dependsOn(tasks.shadowJar) }

spotless {
  java {
    target("src/**/*.java")
    googleJavaFormat("2.0.0")
    removeUnusedImports()
    trimTrailingWhitespace()
    endWithNewline()
  }
  kotlinGradle {
    target("*.gradle.kts")
    ktfmt("0.64")
  }
}

jacoco { toolVersion = "0.8.14" }

tasks.jacocoTestReport {
  dependsOn(tasks.test)
  reports {
    xml.required.set(true)
    html.required.set(true)
  }
}
