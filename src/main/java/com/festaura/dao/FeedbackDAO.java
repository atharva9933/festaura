package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Post-event ratings and comments (Feature 17). */
public class FeedbackDAO {

    /** An event the participant can still review. */
    public record Reviewable(int eventId, String name) {
        @Override
        public String toString() {
            return name;
        }
    }

    public record EventRating(int eventId, String event, int responses, double average) {
    }

    public record Comment(int eventId, int rating, String text) {
    }

    /** Events the user is registered for that have started and that they have not reviewed yet. */
    public List<Reviewable> reviewableFor(int userId) {
        String sql = "SELECT e.event_id, e.name FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
                     "WHERE r.user_id = ? AND r.status = 'REGISTERED' AND e.status IN ('ONGOING','RESULTS_DECLARED','CLOSED') " +
                     "AND NOT EXISTS (SELECT 1 FROM feedback f WHERE f.event_id = e.event_id AND f.user_id = r.user_id) " +
                     "ORDER BY e.name";
        List<Reviewable> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new Reviewable(rs.getInt(1), rs.getString(2)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load reviewable events: " + e.getMessage(), e);
        }
        return out;
    }

    public boolean canReview(int eventId, int userId) {
        return reviewableFor(userId).stream().anyMatch(r -> r.eventId() == eventId);
    }

    public void insert(int eventId, int userId, int rating, String comment) {
        String sql = "INSERT INTO feedback (event_id, user_id, rating, comment) VALUES (?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            ps.setInt(2, userId);
            ps.setInt(3, rating);
            ps.setString(4, comment);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save feedback: " + e.getMessage(), e);
        }
    }

    public List<EventRating> ratingsPerEvent() {
        String sql = "SELECT e.event_id, e.name, COUNT(*), AVG(f.rating) FROM feedback f " +
                     "JOIN events e ON e.event_id = f.event_id GROUP BY e.event_id, e.name";
        List<EventRating> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new EventRating(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getDouble(4)));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load ratings: " + e.getMessage(), e);
        }
        return out;
    }

    public List<Comment> comments() {
        String sql = "SELECT event_id, rating, comment FROM feedback WHERE comment IS NOT NULL AND comment <> ''";
        List<Comment> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new Comment(rs.getInt(1), rs.getInt(2), rs.getString(3)));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load comments: " + e.getMessage(), e);
        }
        return out;
    }
}
