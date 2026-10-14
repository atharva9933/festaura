package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Read-only counts for the dashboards. */
public class StatsDAO {

    /** One row of the category split: events and active registrations per category. */
    public record CategoryStat(String category, int events, int registrations) {
    }

    public int countColleges() {
        return count("SELECT COUNT(*) FROM colleges");
    }

    public int countPublishedEvents() {
        return count("SELECT COUNT(*) FROM events WHERE status <> 'DRAFT'");
    }

    public int countActiveRegistrations() {
        return count("SELECT COUNT(*) FROM event_registrations WHERE status = 'REGISTERED'");
    }

    public List<CategoryStat> categorySplit() {
        String sql = "SELECT COALESCE(ec.category_name, 'Uncategorised') AS category, " +
                     "COUNT(DISTINCT e.event_id) AS events, " +
                     "COUNT(r.registration_id) AS registrations " +
                     "FROM events e " +
                     "LEFT JOIN event_categories ec ON e.category_id = ec.category_id " +
                     "LEFT JOIN event_registrations r ON r.event_id = e.event_id AND r.status = 'REGISTERED' " +
                     "WHERE e.status <> 'DRAFT' " +
                     "GROUP BY category ORDER BY registrations DESC";
        List<CategoryStat> stats = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                stats.add(new CategoryStat(rs.getString(1), rs.getInt(2), rs.getInt(3)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load category split: " + e.getMessage(), e);
        }
        return stats;
    }

    private int count(String sql) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load stats: " + e.getMessage(), e);
        }
    }
}
