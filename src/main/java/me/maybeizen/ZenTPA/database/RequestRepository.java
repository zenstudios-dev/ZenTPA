package me.maybeizen.ZenTPA.database;

import me.maybeizen.ZenTPA.model.RequestType;
import me.maybeizen.ZenTPA.model.TpaRequest;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

public class RequestRepository {

    private final DatabaseManager db;
    private final Logger logger;

    public RequestRepository(DatabaseManager db, Logger logger) {
        this.db = db;
        this.logger = logger;
    }

    public List<TpaRequest> loadAllRequests() {
        long now = System.currentTimeMillis();
        List<TpaRequest> results = new ArrayList<>();

        try (PreparedStatement del = db.getConnection()
                .prepareStatement("DELETE FROM requests WHERE expires_at <= ?")) {
            del.setLong(1, now);
            del.executeUpdate();
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "[ZenTPA] Failed to purge expired requests", e);
        }

        try (Statement stmt = db.getConnection().createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM requests")) {
            while (rs.next()) {
                results.add(rowToRequest(rs));
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "[ZenTPA] Failed to load requests from database", e);
        }

        return results;
    }

    public Map<UUID, Boolean> loadAllPreferences() {
        Map<UUID, Boolean> result = new HashMap<>();
        try (Statement stmt = db.getConnection().createStatement();
             ResultSet rs = stmt.executeQuery("SELECT uuid, accepting FROM preferences")) {
            while (rs.next()) {
                result.put(UUID.fromString(rs.getString("uuid")), rs.getInt("accepting") == 1);
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "[ZenTPA] Failed to load preferences from database", e);
        }
        return result;
    }

    public void insertRequest(TpaRequest req) {
        db.executeAsync(() -> {
            String sql = """
                    INSERT OR IGNORE INTO requests
                        (id, sender_id, sender_name, target_id, target_name, type, created_at, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement ps = db.getConnection().prepareStatement(sql)) {
                ps.setString(1, req.id());
                ps.setString(2, req.senderId().toString());
                ps.setString(3, req.senderName());
                ps.setString(4, req.targetId().toString());
                ps.setString(5, req.targetName());
                ps.setString(6, req.type().name());
                ps.setLong(7, req.createdAt());
                ps.setLong(8, req.expiresAt());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "[ZenTPA] Failed to insert request " + req.id(), e);
            }
        });
    }

    public void deleteRequest(String id) {
        db.executeAsync(() -> {
            try (PreparedStatement ps = db.getConnection()
                    .prepareStatement("DELETE FROM requests WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "[ZenTPA] Failed to delete request " + id, e);
            }
        });
    }

    public void setPreference(UUID uuid, boolean accepting) {
        db.executeAsync(() -> {
            try (PreparedStatement ps = db.getConnection().prepareStatement(
                    "INSERT OR REPLACE INTO preferences (uuid, accepting) VALUES (?, ?)")) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, accepting ? 1 : 0);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "[ZenTPA] Failed to update preference for " + uuid, e);
            }
        });
    }

    private TpaRequest rowToRequest(ResultSet rs) throws SQLException {
        return new TpaRequest(
                rs.getString("id"),
                UUID.fromString(rs.getString("sender_id")),
                rs.getString("sender_name"),
                UUID.fromString(rs.getString("target_id")),
                rs.getString("target_name"),
                RequestType.valueOf(rs.getString("type")),
                rs.getLong("created_at"),
                rs.getLong("expires_at")
        );
    }
}
