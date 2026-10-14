package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class EntryLogDAO {

    /** One line of the gate's recent-scans table. */
    public record Row(LocalDateTime time, String participantName, String result, String reason) {
    }

    /**
     * Records a GRANTED entry unless this participant already has one for the event.
     * The check and the insert are a single statement, so two scans can't both be granted.
     *
     * @return false when an earlier GRANTED entry exists (nothing inserted)
     */
    public boolean logGrantedIfFirst(int userId, int eventId, String method, Integer volunteerId) {
        String sql = "INSERT INTO entry_logs (user_id, event_id, entry_method, volunteer_id, result) " +
                     "SELECT ?, ?, ?, ?, 'GRANTED' FROM DUAL WHERE NOT EXISTS " +
                     "(SELECT 1 FROM entry_logs WHERE user_id = ? AND event_id = ? AND result = 'GRANTED')";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setInt(2, eventId);
            ps.setString(3, method);
            ps.setObject(4, volunteerId, java.sql.Types.INTEGER);
            ps.setInt(5, userId);
            ps.setInt(6, eventId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to log entry: " + e.getMessage(), e);
        }
    }

    public void logDenied(int userId, int eventId, String method, Integer volunteerId, String reason) {
        String sql = "INSERT INTO entry_logs (user_id, event_id, entry_method, volunteer_id, result, reason) " +
                     "VALUES (?, ?, ?, ?, 'DENIED', ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setInt(2, eventId);
            ps.setString(3, method);
            ps.setObject(4, volunteerId, java.sql.Types.INTEGER);
            ps.setString(5, reason);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to log denied entry: " + e.getMessage(), e);
        }
    }

    public List<Row> recentByEvent(int eventId, int limit) {
        String sql = "SELECT l.entry_time, u.full_name, l.result, l.reason FROM entry_logs l " +
                     "JOIN users u ON l.user_id = u.user_id WHERE l.event_id = ? " +
                     "ORDER BY l.entry_time DESC, l.entry_log_id DESC LIMIT ?";
        List<Row> rows = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp t = rs.getTimestamp(1);
                    rows.add(new Row(t == null ? null : t.toLocalDateTime(), rs.getString(2),
                            rs.getString(3), rs.getString(4)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch entry log: " + e.getMessage(), e);
        }
        return rows;
    }
}
