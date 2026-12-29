package com.zenstudios.zentpa.infrastructure.persistence;

import com.zenstudios.zentpa.domain.PlayerPreferences;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.sqlite.JDBC;

/**
 * Single-writer asynchronous SQLite preference store with automated v1 -> v2 schema migration
 * preserving existing {@code preferences(uuid, accepting)} rows and creating a pre-migration
 * backup.
 */
public final class SqlitePreferenceStore implements PreferenceStore {

  private static final int SCHEMA_VERSION = 2;

  @FunctionalInterface
  private interface SqlWork<T> {
    T run() throws SQLException;
  }

  private final ExecutorService executor;
  private final Logger logger;
  private Connection connection;
  private boolean closing;

  public SqlitePreferenceStore(Path dataDirectory, Logger logger) {
    Objects.requireNonNull(dataDirectory, "dataDirectory");
    this.logger = Objects.requireNonNull(logger, "logger");
    this.executor =
        Executors.newSingleThreadExecutor(task -> {
          Thread thread = new Thread(task, "ZenTPA-SQLite");
          thread.setDaemon(true);
          return thread;
        });
    try {
      Files.createDirectories(dataDirectory);
      Path dbFile = dataDirectory.resolve("data.db");
      query(() -> {
        connection = new JDBC().connect("jdbc:sqlite:" + dbFile, new Properties());
        if (connection == null) {
          throw new SQLException("SQLite connection unavailable");
        }
        try (Statement st = connection.createStatement()) {
          st.execute("PRAGMA journal_mode=WAL");
          st.execute("PRAGMA synchronous=NORMAL");
          st.execute("PRAGMA foreign_keys=ON");
        }
        migrateSchema(dbFile);
        return null;
      });
    } catch (IOException | RuntimeException error) {
      close();
      throw new IllegalStateException("Failed to initialize ZenTPA SQLite store", error);
    }
  }

  private void migrateSchema(Path dbFile) throws SQLException {
    int version;
    try (Statement st = connection.createStatement();
        ResultSet rs = st.executeQuery("PRAGMA user_version")) {
      version = rs.next() ? rs.getInt(1) : 0;
    }
    if (version >= SCHEMA_VERSION) {
      return;
    }

    // Create a pre-migration backup if upgrading an existing v0/v1 database.
    if (Files.exists(dbFile) && tableExists("preferences")) {
      Path backup = dbFile.resolveSibling("data.db.v" + Math.max(1, version) + ".bak");
      if (!Files.exists(backup)) {
        try {
          Files.copy(dbFile, backup);
        } catch (IOException error) {
          logger.log(Level.WARNING, "Could not create pre-migration SQLite backup", error);
        }
      }
    }

    boolean previousAutoCommit = connection.getAutoCommit();
    connection.setAutoCommit(false);
    try (Statement st = connection.createStatement()) {
      st.execute(
          "CREATE TABLE IF NOT EXISTS preferences ("
              + "uuid TEXT NOT NULL PRIMARY KEY, "
              + "accepting INTEGER NOT NULL DEFAULT 1, "
              + "auto_accept INTEGER NOT NULL DEFAULT 0, "
              + "notifications INTEGER NOT NULL DEFAULT 1)");
      if (!columnExists("preferences", "auto_accept")) {
        st.execute("ALTER TABLE preferences ADD COLUMN auto_accept INTEGER NOT NULL DEFAULT 0");
      }
      if (!columnExists("preferences", "notifications")) {
        st.execute("ALTER TABLE preferences ADD COLUMN notifications INTEGER NOT NULL DEFAULT 1");
      }
      st.execute(
          "CREATE TABLE IF NOT EXISTS ignored_players ("
              + "owner_uuid TEXT NOT NULL, "
              + "ignored_uuid TEXT NOT NULL, "
              + "PRIMARY KEY (owner_uuid, ignored_uuid))");
      st.execute("PRAGMA user_version = " + SCHEMA_VERSION);
      connection.commit();
    } catch (SQLException error) {
      connection.rollback();
      throw error;
    } finally {
      connection.setAutoCommit(previousAutoCommit);
    }
  }

  private boolean tableExists(String tableName) throws SQLException {
    try (PreparedStatement ps =
        connection.prepareStatement(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?")) {
      ps.setString(1, tableName);
      try (ResultSet rs = ps.executeQuery()) {
        return rs.next();
      }
    }
  }

  private boolean columnExists(String tableName, String columnName) throws SQLException {
    try (Statement st = connection.createStatement();
        ResultSet rs = st.executeQuery("PRAGMA table_info(" + tableName + ")")) {
      while (rs.next()) {
        if (columnName.equalsIgnoreCase(rs.getString("name"))) {
          return true;
        }
      }
      return false;
    }
  }

  @Override
  public Map<UUID, PlayerPreferences> loadAll() {
    return query(() -> {
      Map<UUID, Set<UUID>> ignores = new HashMap<>();
      try (Statement st = connection.createStatement();
          ResultSet rs = st.executeQuery("SELECT owner_uuid, ignored_uuid FROM ignored_players")) {
        while (rs.next()) {
          try {
            UUID owner = UUID.fromString(rs.getString("owner_uuid"));
            UUID ignored = UUID.fromString(rs.getString("ignored_uuid"));
            ignores.computeIfAbsent(owner, k -> new HashSet<>()).add(ignored);
          } catch (IllegalArgumentException bad) {
            logger.log(Level.WARNING, "Skipping malformed ignored_players row", bad);
          }
        }
      }

      Map<UUID, PlayerPreferences> result = new HashMap<>();
      try (Statement st = connection.createStatement();
          ResultSet rs =
              st.executeQuery(
                  "SELECT uuid, accepting, auto_accept, notifications FROM preferences")) {
        while (rs.next()) {
          try {
            UUID id = UUID.fromString(rs.getString("uuid"));
            result.put(
                id,
                new PlayerPreferences(
                    id,
                    rs.getInt("accepting") != 0,
                    rs.getInt("auto_accept") != 0,
                    rs.getInt("notifications") != 0,
                    ignores.getOrDefault(id, Set.of())));
          } catch (IllegalArgumentException bad) {
            logger.log(Level.WARNING, "Skipping malformed preferences row", bad);
          }
        }
      }
      return result;
    });
  }

  @Override
  public void save(PlayerPreferences prefs) {
    Objects.requireNonNull(prefs, "prefs");
    submit(() -> {
      boolean prev = connection.getAutoCommit();
      connection.setAutoCommit(false);
      try {
        try (PreparedStatement ps =
            connection.prepareStatement(
                "INSERT OR REPLACE INTO preferences (uuid, accepting, auto_accept, notifications) "
                    + "VALUES (?, ?, ?, ?)")) {
          ps.setString(1, prefs.playerId().toString());
          ps.setInt(2, prefs.acceptingRequests() ? 1 : 0);
          ps.setInt(3, prefs.autoAccept() ? 1 : 0);
          ps.setInt(4, prefs.notificationsEnabled() ? 1 : 0);
          ps.executeUpdate();
        }
        try (PreparedStatement del =
            connection.prepareStatement("DELETE FROM ignored_players WHERE owner_uuid = ?")) {
          del.setString(1, prefs.playerId().toString());
          del.executeUpdate();
        }
        if (!prefs.ignoredPlayers().isEmpty()) {
          try (PreparedStatement ins =
              connection.prepareStatement(
                  "INSERT OR IGNORE INTO ignored_players (owner_uuid, ignored_uuid) VALUES (?, ?)")) {
            for (UUID ignored : prefs.ignoredPlayers()) {
              ins.setString(1, prefs.playerId().toString());
              ins.setString(2, ignored.toString());
              ins.addBatch();
            }
            ins.executeBatch();
          }
        }
        connection.commit();
      } catch (SQLException error) {
        connection.rollback();
        throw error;
      } finally {
        connection.setAutoCommit(prev);
      }
      return null;
    });
  }

  private <T> T query(SqlWork<T> work) {
    try {
      return executor.submit(work::run).get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("SQLite query interrupted", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException("SQLite query failed", e.getCause());
    }
  }

  private synchronized void submit(SqlWork<Void> work) {
    if (closing) {
      return;
    }
    executor.execute(() -> {
      try {
        work.run();
      } catch (SQLException error) {
        logger.log(Level.SEVERE, "Failed to persist ZenTPA preference update", error);
      }
    });
  }

  @Override
  public synchronized void close() {
    if (closing) {
      return;
    }
    closing = true;
    executor.execute(() -> {
      try {
        if (connection != null) {
          connection.close();
        }
      } catch (SQLException error) {
        logger.log(Level.WARNING, "Failed to close ZenTPA SQLite connection", error);
      }
    });
    executor.shutdown();
    try {
      if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
        logger.warning("Timed out waiting for ZenTPA SQLite writer to drain");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
