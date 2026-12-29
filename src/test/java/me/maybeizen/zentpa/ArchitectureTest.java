package me.maybeizen.zentpa;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
  @Test
  void domainAndWorkflowsDoNotDependOnServerOrPersistenceAdapters() {
    var classes =
        new ClassFileImporter()
            .importPackages("me.maybeizen.zentpa.domain", "me.maybeizen.zentpa.application");
    noClasses()
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "org.bukkit..",
            "io.papermc..",
            "java.sql..",
            "me.maybeizen.zentpa.paper..",
            "me.maybeizen.zentpa.persistence..",
            "me.maybeizen.zentpa.integration..")
        .check(classes);
    noClasses()
        .that()
        .resideInAPackage("..domain..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("..application..")
        .check(classes);
  }
}
