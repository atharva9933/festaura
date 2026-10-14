package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public class EmailLogDAO {

    public void insert(String recipient, String subject, String triggerType, boolean sent, String error) {
        String sql = "INSERT INTO email_logs (recipient_email, subject, trigger_type, status, error_message) " +
                     "VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, recipient);
            ps.setString(2, truncate(subject, 255));
            ps.setString(3, triggerType);
            ps.setString(4, sent ? "SENT" : "FAILED");
            ps.setString(5, error == null ? null : truncate(error, 255));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to write email log: " + e.getMessage(), e);
        }
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
