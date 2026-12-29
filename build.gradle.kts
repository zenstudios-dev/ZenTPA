import java.io.DataInputStream
import java.util.zip.ZipFile

plugins {
  java
  jacoco
  id("com.diffplug.spotless") version "8.10.4"
  id("com.github.spotbugs") version "6.5.13"
  id("com.gradleup.shadow") version "9.3.0"
}

providers.gradleProperty("buildOutput").orNull?.let { layout.buildDirectory.set(file(it)) }

group = "me.maybeizen"

version = "v1.1.0-alpha.1+mc1.21-26.3"

repositories {
  mavenCentral()
  maven("https://repo.papermc.io/repository/maven-public/")
  maven("https://repo.extendedclip.com/releases/")
  maven("https://jitpack.io")
}

val paperApiVersion = providers.gradleProperty("paperApiVersion").getOrElse("1.21-R0.1-SNAPSHOT")
val paperApiGroup = providers.gradleProperty("paperApiGroup").getOrElse("io.papermc.paper")
val paperApiArtifact = if (paperApiGroup == "dev.folia") "folia-api" else "paper-api"

dependencies {
  compileOnly("$paperApiGroup:$paperApiArtifact:$paperApiVersion")
  compileOnly("me.clip:placeholderapi:2.12.2")
  compileOnly("com.github.MilkBowl:VaultAPI:1.7.1")
  compileOnly("com.github.spotbugs:spotbugs-annotations:4.10.5")
  // Keep the native SQLite driver intact, including its service descriptor and native resources.
  implementation("org.xerial:sqlite-jdbc:3.47.1.0") {
    exclude(group = "org.slf4j", module = "slf4j-api")
  }
  testImplementation("io.papermc.paper:paper-api:1.21-R0.1-SNAPSHOT")
  testImplementation("me.clip:placeholderapi:2.12.2")
  testImplementation("com.github.MilkBowl:VaultAPI:1.7.1")
  testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
  testImplementation("org.mockito:mockito-core:5.20.0")
  testImplementation("com.tngtech.archunit:archunit:1.4.1")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
  testRuntimeOnly("org.slf4j:slf4j-simple:2.0.16")
}

java {
  toolchain.languageVersion.set(
      JavaLanguageVersion.of(providers.gradleProperty("apiJava").getOrElse("21").toInt())
  )
}

tasks.withType<JavaCompile>().configureEach {
  options.release.set(21)
  options.encoding = "UTF-8"
  options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.test {
  useJUnitPlatform()
  // The subclass mock maker avoids runtime agent attachment and works on Java 21 and 25.
}

tasks.processResources {
  inputs.property("version", project.version)
  filesMatching("paper-plugin.yml") {
    filter { line -> if (line.startsWith("version:")) "version: ${project.version}" else line }
  }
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

val verifyPluginJar by
    tasks.registering {
      dependsOn(tasks.shadowJar)
      inputs.file(tasks.shadowJar.flatMap { it.archiveFile })
      doLast {
        ZipFile(tasks.shadowJar.get().archiveFile.get().asFile).use { jar ->
          check(jar.getEntry("plugin.yml") == null) {
            "Legacy plugin descriptor must not be packaged"
          }
          val metadata =
              jar.getInputStream(jar.getEntry("paper-plugin.yml")).bufferedReader().use {
                it.readText()
              }
          check(metadata.contains("version: ${project.version}")) { "Incorrect plugin version" }
          check(metadata.contains("api-version: \"1.21\"")) { "Incorrect minimum API version" }
          check(metadata.contains("folia-supported: true")) { "Missing Folia opt-in" }
          check(jar.getEntry("org/sqlite/JDBC.class") != null) { "SQLite driver is missing" }
          val service =
              jar.getEntry("META-INF/services/java.sql.Driver")
                  ?: error("SQLite service descriptor is missing")
          check(
              jar.getInputStream(service)
                  .bufferedReader()
                  .use { it.readText() }
                  .contains("org.sqlite.JDBC")
          )
          check(jar.entries().asSequence().any { it.name.startsWith("org/sqlite/native/") }) {
            "SQLite native libraries are missing"
          }
          jar.entries()
              .asSequence()
              .filter { it.name.startsWith("me/maybeizen/") && it.name.endsWith(".class") }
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

val compatibility by sourceSets.creating
val targetApi by configurations.creating

dependencies {
  add(compatibility.implementationConfigurationName, "org.ow2.asm:asm:9.9")
  add(targetApi.name, "$paperApiGroup:$paperApiArtifact:$paperApiVersion")
}

tasks.register<JavaExec>("verifyApiLinkage") {
  dependsOn(tasks.named(compatibility.classesTaskName))
  if (!providers.gradleProperty("releaseJar").isPresent) dependsOn(tasks.shadowJar)
  classpath = compatibility.runtimeClasspath
  mainClass.set("me.maybeizen.zentpa.ApiLinkageCheck")
  doFirst {
    args =
        listOf(
            providers
                .gradleProperty("releaseJar")
                .getOrElse(tasks.shadowJar.get().archiveFile.get().asFile.absolutePath)
        ) + targetApi.files.map { it.absolutePath }
  }
}

// Explicitly requested test fixture; excluded from assemble/build and the release artifact.
val serverTest by sourceSets.creating { compileClasspath += sourceSets.main.get().compileClasspath }

tasks.register<Jar>("serverTestJar") {
  dependsOn(tasks.named(serverTest.classesTaskName))
  from(serverTest.output)
  archiveBaseName.set("ZenTPAVerifier")
  archiveVersion.set("1.0.0")
  destinationDirectory.set(layout.buildDirectory.dir("verification"))
}

spotless {
  java {
    target("src/**/*.java")
    googleJavaFormat("1.30.0")
    removeUnusedImports()
    trimTrailingWhitespace()
    endWithNewline()
  }
  kotlinGradle {
    target("*.gradle.kts")
    ktfmt("0.58")
  }
}

spotbugs {
  toolVersion.set("4.10.5")
  effort.set(com.github.spotbugs.snom.Effort.MAX)
  reportLevel.set(com.github.spotbugs.snom.Confidence.MEDIUM)
}

tasks.withType<com.github.spotbugs.snom.SpotBugsTask>().configureEach {
  enabled = name == "spotbugsMain"
  reports.create("html") { required.set(true) }
}

jacoco { toolVersion = "0.8.14" }

tasks.jacocoTestReport {
  dependsOn(tasks.test)
  reports {
    xml.required.set(true)
    html.required.set(true)
  }
}

tasks.jacocoTestCoverageVerification {
  dependsOn(tasks.test)
  violationRules {
    rule {
      element = "PACKAGE"
      includes = listOf("me.maybeizen.zentpa.domain")
      limit {
        counter = "LINE"
        minimum = "0.90".toBigDecimal()
      }
      limit {
        counter = "BRANCH"
        minimum = "0.80".toBigDecimal()
      }
    }
  }
}

tasks.check { dependsOn(tasks.jacocoTestReport, tasks.jacocoTestCoverageVerification) }

val benchmark by
    sourceSets.creating {
      compileClasspath += sourceSets.main.get().output
      runtimeClasspath += sourceSets.main.get().output
    }

dependencies {
  add(benchmark.implementationConfigurationName, "org.openjdk.jmh:jmh-core:1.37")
  add(
      benchmark.annotationProcessorConfigurationName,
      "org.openjdk.jmh:jmh-generator-annprocess:1.37",
  )
}

tasks.register<JavaExec>("benchmark") {
  dependsOn(tasks.named(benchmark.classesTaskName))
  classpath = benchmark.runtimeClasspath
  mainClass.set("org.openjdk.jmh.Main")
  doFirst { layout.buildDirectory.dir("reports").get().asFile.mkdirs() }
  args(
      "RequestStoreBenchmark",
      "-wi",
      "2",
      "-i",
      "3",
      "-w",
      "300ms",
      "-r",
      "300ms",
      "-f",
      "1",
      "-rf",
      "json",
      "-rff",
      layout.buildDirectory.file("reports/benchmarks.json").get().asFile.absolutePath,
  )
}

configurations.testCompileOnly { extendsFrom(configurations.compileOnly.get()) }

dependencies {
  add(benchmark.compileOnlyConfigurationName, "com.github.spotbugs:spotbugs-annotations:4.10.5")
}
