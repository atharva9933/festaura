package com.festaura.dao;

import com.festaura.util.DBConnection;
import com.festaura.vision.FaceMatcher;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class FaceEncodingDAO {

    /** Stores (or replaces) the participant's face and updates users.photo_path, in one transaction. */
    public void save(int userId, String encodingData, String photoPath) {
        String upsert = "INSERT INTO face_encodings (user_id, encoding_data, photo_path) VALUES (?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE encoding_data = VALUES(encoding_data), " +
                        "photo_path = VALUES(photo_path), created_at = CURRENT_TIMESTAMP";
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(upsert)) {
                    ps.setInt(1, userId);
                    ps.setString(2, encodingData);
                    ps.setString(3, photoPath);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement("UPDATE users SET photo_path = ? WHERE user_id = ?")) {
                    ps.setString(1, photoPath);
                    ps.setInt(2, userId);
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save face encoding: " + e.getMessage(), e);
        }
    }

    public boolean exists(int userId) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM face_encodings WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to check face encoding: " + e.getMessage(), e);
        }
    }

    /** Photo path stored for the participant, or null. */
    public String findPhotoPath(int userId) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT photo_path FROM face_encodings WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch photo path: " + e.getMessage(), e);
        }
    }

    /** Enrolled faces of everyone with an active registration for the event (the gate's gallery). */
    public List<FaceMatcher.Enrolled> findByEvent(int eventId) {
        String sql = "SELECT f.user_id, u.full_name, f.encoding_data FROM face_encodings f " +
                     "JOIN users u ON f.user_id = u.user_id " +
                     "JOIN event_registrations r ON r.user_id = f.user_id " +
                     "WHERE r.event_id = ? AND r.status = 'REGISTERED'";
        List<FaceMatcher.Enrolled> list = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    float[] emb = FaceMatcher.deserialize(rs.getString(3));
                    if (emb != null) list.add(new FaceMatcher.Enrolled(rs.getInt(1), rs.getString(2), emb));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load faces for event: " + e.getMessage(), e);
        }
        return list;
    }
}
