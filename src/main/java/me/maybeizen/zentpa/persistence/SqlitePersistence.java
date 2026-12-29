package me.maybeizen.zentpa.persistence;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import me.maybeizen.zentpa.application.port.PersistenceStore;
import me.maybeizen.zentpa.domain.RequestType;
import me.maybeizen.zentpa.domain.TpaRequest;
import org.sqlite.JDBC;

/** One executor owns every operation on the connection, including startup reads and closing. */
public final class SqlitePersistence implements PersistenceStore {
  @FunctionalInterface
  private interface SqlWork<T> {
    T run() throws SQLException;
  }

  private final ExecutorService executor;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final Logger logger;

  private final Clock clock;
  private Connection connection;
  private boolean closing;

  public SqlitePersistence(Path directory, Logger logger, Clock clock) {
    this.logger = logger;
    this.clock = clock;
    executor =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "ZenTPA-Database");
              thread.setDaemon(true);
              return thread;
            });
    try {
      Files.createDirectories(directory);
      query(
          () -> {
            connection =
                new JDBC().connect("jdbc:sqlite:" + directory.resolve("data.db"), new Properties());
            if (connection == null) throw new SQLException("SQLite connection is unavailable");
            try (Statement statement = connection.createStatement()) {
              statement.execute("PRAGMA journal_mode=WAL");
              statement.execute("PRAGMA synchronous=NORMAL");
              statement.execute(
                  "CREATE TABLE IF NOT EXISTS requests (id TEXT NOT NULL PRIMARY KEY, sender_id TEXT NOT NULL, sender_name TEXT NOT NULL, target_id TEXT NOT NULL, target_name TEXT NOT NULL, type TEXT NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)");
              statement.execute(
                  "CREATE TABLE IF NOT EXISTS preferences (uuid TEXT NOT NULL PRIMARY KEY, accepting INTEGER NOT NULL DEFAULT 1)");
            }
            return null;
          });
    } catch (java.io.IOException | RuntimeException e) {
      close();
      throw new IllegalStateException("Could not initialize SQLite", e);
    }
  }

  private <T> T query(SqlWork<T> work) {
    try {
      return executor.submit(() -> work.run()).get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Database operation interrupted", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException("Database operation failed", e.getCause());
    }
  }

  private synchronized void submit(SqlWork<Void> work) {
    if (closing) return;
    executor.execute(
        () -> {
          try {
            work.run();
          } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database write failed", e);
          }
        });
  }

  @Override
  public Snapshot load() {
    return query(
        () -> {
          try (PreparedStatement statement =
              connection.prepareStatement("DELETE FROM requests WHERE expires_at <= ?")) {
            statement.setLong(1, clock.millis());
            statement.executeUpdate();
          }
          List<TpaRequest> requests = new ArrayList<>();
          Map<UUID, Boolean> preferences = new HashMap<>();
          try (Statement statement = connection.createStatement();
              ResultSet rows =
                  statement.executeQuery("SELECT * FROM requests ORDER BY created_at, id")) {
            while (rows.next()) {
              try {
                requests.add(decode(rows));
              } catch (IllegalArgumentException e) {
                logger.log(
                    Level.WARNING, "Skipping malformed stored request " + rows.getString("id"), e);
              }
            }
          }
          try (Statement statement = connection.createStatement();
              ResultSet rows = statement.executeQuery("SELECT uuid, accepting FROM preferences")) {
            while (rows.next()) {
              try {
                preferences.put(
                    UUID.fromString(required(rows, "uuid")), rows.getInt("accepting") != 0);
              } catch (IllegalArgumentException e) {
                logger.log(Level.WARNING, "Skipping malformed stored preference", e);
              }
            }
          }
          return new Snapshot(requests, preferences);
        });
  }

  private String required(ResultSet row, String column) throws SQLException {
    String value = row.getString(column);
    if (value == null) throw new IllegalArgumentException("Missing stored field: " + column);
    return value;
  }

  private TpaRequest decode(ResultSet row) throws SQLException {
    return new TpaRequest(
        required(row, "id"),
        UUID.fromString(required(row, "sender_id")),
        required(row, "sender_name"),
        UUID.fromString(required(row, "target_id")),
        required(row, "target_name"),
        RequestType.valueOf(required(row, "type")),
        row.getLong("created_at"),
        row.getLong("expires_at"));
  }

  @Override
  public void insertRequest(TpaRequest request) {
    submit(
        () -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "INSERT OR IGNORE INTO requests (id,sender_id,sender_name,target_id,target_name,type,created_at,expires_at) VALUES (?,?,?,?,?,?,?,?)")) {
            statement.setString(1, request.id());
            statement.setString(2, request.senderId().toString());
            statement.setString(3, request.senderName());
            statement.setString(4, request.targetId().toString());
            statement.setString(5, request.targetName());
            statement.setString(6, request.type().name());
            statement.setLong(7, request.createdAt());
            statement.setLong(8, request.expiresAt());
            statement.executeUpdate();
          }
          return null;
        });
  }

  @Override
  public void deleteRequest(String id) {
    submit(
        () -> {
          try (PreparedStatement statement =
              connection.prepareStatement("DELETE FROM requests WHERE id = ?")) {
            statement.setString(1, id);
            statement.executeUpdate();
          }
          return null;
        });
  }

  @Override
  public void setPreference(UUID id, boolean accepting) {
    submit(
        () -> {
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "INSERT OR REPLACE INTO preferences (uuid, accepting) VALUES (?,?)")) {
            statement.setString(1, id.toString());
            statement.setInt(2, accepting ? 1 : 0);
            statement.executeUpdate();
          }
          return null;
        });
  }

  @Override
  public synchronized void close() {
    if (closing) return;
    closing = true;
    executor.execute(
        () -> {
          try {
            if (connection != null) connection.close();
          } catch (SQLException e) {
            logger.log(Level.WARNING, "Could not close SQLite", e);
          }
        });
    executor.shutdown();
    try {
      if (!executor.awaitTermination(5, TimeUnit.SECONDS))
        logger.warning("Database writes are still draining");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
