package me.maybeizen.ZenTPA.database;

import me.maybeizen.ZenTPA.ZenTPA;
import org.sqlite.JDBC;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class DatabaseManager {

    private final ZenTPA plugin;
    private Connection connection;
    private final ExecutorService executor;

    public DatabaseManager(ZenTPA plugin) {
        this.plugin = plugin;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ZenTPA-Database");
            t.setDaemon(true);
            return t;
        });
    }

    public void initialize() throws SQLException {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }

        File dbFile = new File(dataFolder, "data.db");

        JDBC driver = new JDBC();
        Properties props = new Properties();
        connection = driver.connect("jdbc:sqlite:" + dbFile.getAbsolutePath(), props);

        if (connection == null) {
            throw new SQLException("[ZenTPA] SQLite driver returned null — check the database path.");
        }

        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL");
            stmt.execute("PRAGMA synchronous=NORMAL");
            createTables(stmt);
        }

        plugin.getLogger().info("[ZenTPA] SQLite database initialised at: " + dbFile.getAbsolutePath());
    }

    private void createTables(Statement stmt) throws SQLException {
        stmt.execute("""
                CREATE TABLE IF NOT EXISTS requests (
                    id          TEXT    NOT NULL PRIMARY KEY,
                    sender_id   TEXT    NOT NULL,
                    sender_name TEXT    NOT NULL,
                    target_id   TEXT    NOT NULL,
                    target_name TEXT    NOT NULL,
                    type        TEXT    NOT NULL,
                    created_at  INTEGER NOT NULL,
                    expires_at  INTEGER NOT NULL
                )
                """);

        stmt.execute("""
                CREATE TABLE IF NOT EXISTS preferences (
                    uuid      TEXT    NOT NULL PRIMARY KEY,
                    accepting INTEGER NOT NULL DEFAULT 1
                )
                """);
    }

    public void executeAsync(Runnable task) {
        executor.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "[ZenTPA] Async database task failed", e);
            }
        });
    }

    public Connection getConnection() {
        return connection;
    }

    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("[ZenTPA] Database executor did not terminate cleanly.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }

        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                plugin.getLogger().info("[ZenTPA] SQLite connection closed.");
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "[ZenTPA] Error closing SQLite connection", e);
        }
    }
}
