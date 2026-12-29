package com.zenstudios.zentpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zenstudios.zenlib.internal.YamlConfigService;
import com.zenstudios.zenlib.internal.YamlMessageService;
import com.zenstudios.zentpa.config.ZenTpaConfig;
import com.zenstudios.zentpa.domain.PlayerPreferences;
import com.zenstudios.zentpa.infrastructure.persistence.SqlitePreferenceStore;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.JDBC;

final class MigrationAndPersistenceTest {

  @Test
  void migratesLegacyV1ConfigPreservingAdminSettings(@TempDir Path tempDir) throws Exception {
    Path file = tempDir.resolve("config.yml");
    Files.writeString(
        file,
        """
        request-timeout: 45
        cooldown: 20
        default-accepting: false
        allow-multiple-incoming: false
        warmup-seconds: 5
        cancel-on-move: true
        currency-cost: 12.5
        """,
        StandardCharsets.UTF_8);

    var managed = new YamlConfigService().load(file, null, ZenTpaConfig.schema());
    ZenTpaConfig cfg = managed.current();

    assertEquals(2, managed.schemaVersion());
    assertEquals(45, cfg.requestTimeoutSeconds());
    assertEquals(20, cfg.requestCooldownSeconds());
    assertFalse(cfg.defaultAccepting());
    assertEquals(1, cfg.maxIncomingRequests());
    assertEquals(5, cfg.warmupSeconds());
    assertEquals(12.5, cfg.currencyCost());
    assertTrue(Files.exists(tempDir.resolve("config.yml.v1.bak")));
  }

  @Test
  void migratesLegacyV1SqlitePreferencesAndPersistsIgnoreLists(@TempDir Path tempDir)
      throws Exception {
    UUID alice = UUID.randomUUID();
    UUID mallory = UUID.randomUUID();
    Path db = tempDir.resolve("data.db");

    // Seed legacy v1 SQLite schema (only uuid + accepting columns, user_version=0).
    try (Connection conn = new JDBC().connect("jdbc:sqlite:" + db, new Properties());
        Statement st = conn.createStatement()) {
      st.execute(
          "CREATE TABLE preferences (uuid TEXT NOT NULL PRIMARY KEY, accepting INTEGER NOT NULL DEFAULT 1)");
      st.execute("INSERT INTO preferences (uuid, accepting) VALUES ('" + alice + "', 0)");
    }

    try (SqlitePreferenceStore store =
        new SqlitePreferenceStore(tempDir, Logger.getAnonymousLogger())) {
      assertTrue(Files.exists(tempDir.resolve("data.db.v1.bak")));
      var loaded = store.loadAll();
      assertTrue(loaded.containsKey(alice));
      assertFalse(loaded.get(alice).acceptingRequests());
      assertFalse(loaded.get(alice).autoAccept());

      store.save(new PlayerPreferences(alice, true, true, true, Set.of(mallory)));
    }

    // Reopen and confirm v2 data survived restart cleanly.
    try (SqlitePreferenceStore reopened =
        new SqlitePreferenceStore(tempDir, Logger.getAnonymousLogger())) {
      var loaded = reopened.loadAll();
      PlayerPreferences prefs = loaded.get(alice);
      assertTrue(prefs.acceptingRequests());
      assertTrue(prefs.autoAccept());
      assertTrue(prefs.isIgnoring(mallory));
    }
  }

  @Test
  void bundledEnglishMessagesAreValidMiniMessage(@TempDir Path tempDir) {
    var bundle =
        new YamlMessageService()
            .load(
                tempDir.resolve("messages"),
                Locale.US,
                "prefix",
                Map.of("en_US", () -> getClass().getResourceAsStream("/messages/en_US.yml")));
    assertNotNull(bundle.renderRaw("request-received"));
    assertNotNull(bundle.renderRaw("list-entry-incoming-here"));
    assertNotNull(bundle.renderRaw("help-body"));
  }
}
