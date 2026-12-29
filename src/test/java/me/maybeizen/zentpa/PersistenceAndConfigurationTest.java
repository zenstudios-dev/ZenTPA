package me.maybeizen.zentpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.logging.Logger;
import me.maybeizen.zentpa.domain.RequestType;
import me.maybeizen.zentpa.domain.TpaRequest;
import me.maybeizen.zentpa.paper.Configuration;
import me.maybeizen.zentpa.persistence.SqlitePersistence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PersistenceAndConfigurationTest {
  @TempDir Path directory;

  private Configuration configuration() throws Exception {
    for (String resource : List.of("config.yml", "messages.yml")) {
      try (var stream =
          Objects.requireNonNull(getClass().getClassLoader().getResourceAsStream(resource))) {
        Files.copy(stream, directory.resolve(resource));
      }
    }
    return new Configuration(directory);
  }

  @Test
  void reloadPublishesBothFilesTogetherAndPreservesPreviousSnapshotOnError() throws Exception {
    Configuration config = configuration();
    var original = config.snapshot();
    assertThrows(UnsupportedOperationException.class, () -> original.messages().clear());
    Files.writeString(directory.resolve("config.yml"), "warmup-seconds: 8\n");
    Files.writeString(
        directory.resolve("messages.yml"), "prefix: '&aNew'\nteleport-success: '&bWelcome'\n");
    config.reload();
    assertEquals(8, config.settings().warmupSeconds());
    assertEquals("&bWelcome", config.snapshot().messages().get("teleport-success"));
    assertTrue(config.snapshot().components().containsKey("teleport-success"));
    assertTrue(config.snapshot().messages().containsKey("teleport-failed"));
    var good = config.snapshot();
    Files.writeString(directory.resolve("messages.yml"), "prefix: [\n");
    assertThrows(IllegalArgumentException.class, config::reload);
    assertSame(good, config.snapshot());
    Files.writeString(directory.resolve("messages.yml"), "prefix: '&cOther'\n");
    Files.writeString(directory.resolve("config.yml"), "warmup-seconds: invalid\n");
    assertThrows(IllegalArgumentException.class, config::reload);
    assertSame(good, config.snapshot());
    assertEquals(3, original.settings().warmupSeconds());
  }

  @Test
  void invalidTypesAndNonfiniteCostsAreRejectedWithoutOverwritingFiles() throws Exception {
    Configuration config = configuration();
    for (String invalid :
        List.of("currency-cost: .NaN\n", "enable-sounds: maybe\n", "request-timeout: 1.5\n")) {
      Files.writeString(directory.resolve("config.yml"), invalid);
      assertThrows(IllegalArgumentException.class, config::reload);
      assertEquals(invalid, Files.readString(directory.resolve("config.yml")));
    }
  }

  @Test
  void writesDrainBeforeCloseAndDataSurvivesRestart() {
    var time = new Fakes.Time();
    var db = new SqlitePersistence(directory, Logger.getLogger("test"), time);
    UUID sender = UUID.randomUUID(), target = UUID.randomUUID();
    var first =
        new TpaRequest("first", sender, "Alice", target, "Bob", RequestType.TPA, 1000, 5000);
    db.insertRequest(first);
    db.deleteRequest(first.id());
    var second =
        new TpaRequest("second", sender, "Alice", target, "Bob", RequestType.TPA_HERE, 1000, 5000);
    db.insertRequest(second);
    db.setPreference(sender, false);
    db.close();
    db.close();
    db.deleteRequest(second.id());
    try (var restored = new SqlitePersistence(directory, Logger.getLogger("test"), time)) {
      assertEquals(List.of(second), restored.load().requests());
      assertEquals(false, restored.load().preferences().get(sender));
      time.now = 5000;
      assertTrue(restored.load().requests().isEmpty());
    }
  }

  @Test
  void malformedRowsDoNotHideValidRecords() throws Exception {
    Fakes.Time time = new Fakes.Time();
    try (var initial = new SqlitePersistence(directory, Logger.getLogger("test"), time)) {
      assertTrue(initial.load().requests().isEmpty());
    }
    try (Connection connection =
            DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("data.db"));
        Statement statement = connection.createStatement()) {
      statement.execute(
          "INSERT INTO requests VALUES ('bad','broken','Alice','broken','Bob','TPA',1000,5000)");
      statement.execute("INSERT INTO preferences VALUES ('broken',1)");
    }
    try (var db = new SqlitePersistence(directory, Logger.getLogger("test"), time)) {
      var valid =
          new TpaRequest(
              "valid",
              UUID.randomUUID(),
              "Alice",
              UUID.randomUUID(),
              "Bob",
              RequestType.TPA,
              1000,
              5000);
      db.insertRequest(valid);
      db.setPreference(valid.senderId(), true);
      assertEquals(List.of(valid), db.load().requests());
      assertEquals(Map.of(valid.senderId(), true), db.load().preferences());
    }
  }

  @Test
  void initializationFailureClosesExecutor() throws Exception {
    Path file = directory.resolve("file");
    Files.writeString(file, "not a directory");
    assertThrows(
        IllegalStateException.class,
        () -> new SqlitePersistence(file, Logger.getLogger("test"), new Fakes.Time()));
  }
}
