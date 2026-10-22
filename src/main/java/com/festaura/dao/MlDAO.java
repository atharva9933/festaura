package com.festaura.dao;

import com.festaura.ml.NoShowPredictor;
import com.festaura.ml.RegRecord;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the behaviour data the Mind models learn from and stores what they produce. */
public class MlDAO {

    /** Registration plus whether its event is finished (training) or still to come (prediction). */
    public record RegRow(RegRecord record, boolean finished) {
    }

    public record OpenEvent(int eventId, int categoryId, String name, String categoryName) {
    }

    public record UpcomingEvent(int eventId, String name, int registered) {
    }

    public record ForecastRow(String participant, String college, double probShow) {
    }

    public record ClusterCount(String label, int participants) {
    }

    private static final String EVENT_DATE =
            "COALESCE((SELECT MIN(ss.slot_date) FROM schedule_slots ss WHERE ss.event_id = e.event_id), f.start_date)";

    /** Active registrations of events that have a category; finished events carry the attendance outcome. */
    public List<RegRow> registrationRows() {
        String sql = "SELECT r.user_id, r.event_id, e.category_id, e.entry_fee, r.registered_at, " + EVENT_DATE + " AS event_date, " +
                     "e.status, EXISTS(SELECT 1 FROM entry_logs el WHERE el.user_id = r.user_id " +
                     "AND el.event_id = r.event_id AND el.result = 'GRANTED') AS attended " +
                     "FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
                     "JOIN fests f ON f.fest_id = e.fest_id " +
                     "WHERE r.status = 'REGISTERED' AND e.category_id IS NOT NULL AND e.status <> 'DRAFT'";
        List<RegRow> rows = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp registered = rs.getTimestamp("registered_at");
                Date eventDate = rs.getDate("event_date");
                String status = rs.getString("status");
                boolean finished = status.equals("CLOSED") || status.equals("RESULTS_DECLARED");
                rows.add(new RegRow(new RegRecord(rs.getInt("user_id"), rs.getInt("event_id"), rs.getInt("category_id"),
                        rs.getDouble("entry_fee"),
                        registered == null ? null : registered.toLocalDateTime(),
                        eventDate == null ? null : eventDate.toLocalDate(),
                        rs.getBoolean("attended")), finished));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load registration history: " + e.getMessage(), e);
        }
        return rows;
    }

    /** userId -> collegeId for participants that belong to a college. */
    public Map<Integer, Integer> participantColleges() {
        String sql = "SELECT u.user_id, u.college_id FROM users u JOIN roles ro ON ro.role_id = u.role_id " +
                     "WHERE ro.role_name = 'PARTICIPANT' AND u.college_id IS NOT NULL";
        Map<Integer, Integer> out = new HashMap<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.put(rs.getInt(1), rs.getInt(2));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load participant colleges: " + e.getMessage(), e);
        }
        return out;
    }

    /** Events a participant can still register for, with their category. */
    public List<OpenEvent> openEvents() {
        String sql = "SELECT e.event_id, e.category_id, e.name, ec.category_name FROM events e " +
                     "JOIN event_categories ec ON ec.category_id = e.category_id WHERE e.status = 'REG_OPEN'";
        List<OpenEvent> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new OpenEvent(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getString(4)));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load open events: " + e.getMessage(), e);
        }
        return out;
    }

    // ---------- results ----------

    public void replaceRecommendations(int userId, Map<Integer, Double> scoreByEvent, String algorithm) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM ml_recommendations WHERE user_id = ?");
                 PreparedStatement ins = conn.prepareStatement(
                         "INSERT INTO ml_recommendations (user_id, event_id, score, algorithm) VALUES (?, ?, ?, ?)")) {
                del.setInt(1, userId);
                del.executeUpdate();
                for (var e : scoreByEvent.entrySet()) {
                    ins.setInt(1, userId);
                    ins.setInt(2, e.getKey());
                    ins.setDouble(3, Math.min(0.9999, e.getValue()));
                    ins.setString(4, algorithm);
                    ins.addBatch();
                }
                ins.executeBatch();
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save recommendations: " + e.getMessage(), e);
        }
    }

    public void replaceClusters(Map<Integer, String> labelByUser) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM ml_clusters");
                 PreparedStatement ins = conn.prepareStatement(
                         "INSERT INTO ml_clusters (user_id, cluster_label) VALUES (?, ?)")) {
                del.executeUpdate();
                for (var e : labelByUser.entrySet()) {
                    ins.setInt(1, e.getKey());
                    ins.setString(2, e.getValue());
                    ins.addBatch();
                }
                ins.executeBatch();
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save clusters: " + e.getMessage(), e);
        }
    }

    public void replacePredictions(List<NoShowPredictor.Prediction> predictions) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM ml_predictions");
                 PreparedStatement ins = conn.prepareStatement(
                         "INSERT INTO ml_predictions (event_id, user_id, predicted_attendance, probability) VALUES (?, ?, ?, ?)")) {
                del.executeUpdate();
                for (var p : predictions) {
                    ins.setInt(1, p.eventId());
                    ins.setInt(2, p.userId());
                    ins.setString(3, p.likely() ? "LIKELY" : "UNLIKELY");
                    ins.setDouble(4, Math.min(0.9999, p.probShow()));
                    ins.addBatch();
                }
                ins.executeBatch();
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save predictions: " + e.getMessage(), e);
        }
    }

    // ---------- read back for the screens ----------

    public List<ClusterCount> clusterCounts() {
        String sql = "SELECT cluster_label, COUNT(*) FROM ml_clusters GROUP BY cluster_label ORDER BY COUNT(*) DESC";
        List<ClusterCount> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new ClusterCount(rs.getString(1), rs.getInt(2)));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load clusters: " + e.getMessage(), e);
        }
        return out;
    }

    /** Events that have saved predictions, with how many registrations were predicted. */
    public List<UpcomingEvent> predictedEvents() {
        String sql = "SELECT e.event_id, e.name, COUNT(*) FROM ml_predictions p " +
                     "JOIN events e ON e.event_id = p.event_id GROUP BY e.event_id, e.name ORDER BY e.name";
        List<UpcomingEvent> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new UpcomingEvent(rs.getInt(1), rs.getString(2), rs.getInt(3)));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load predicted events: " + e.getMessage(), e);
        }
        return out;
    }

    /** Saved predictions for one event, least likely to attend first. */
    public List<ForecastRow> forecastFor(int eventId) {
        String sql = "SELECT u.full_name, c.college_name, p.probability FROM ml_predictions p " +
                     "JOIN users u ON u.user_id = p.user_id LEFT JOIN colleges c ON c.college_id = u.college_id " +
                     "WHERE p.event_id = ? ORDER BY p.probability, u.full_name";
        List<ForecastRow> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new ForecastRow(rs.getString(1), rs.getString(2), rs.getDouble(3)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load forecast: " + e.getMessage(), e);
        }
        return out;
    }

    /** userId -> show probabilities across all their saved predictions (for the sponsor estimate). */
    public Map<Integer, List<Double>> savedProbabilitiesByUser() {
        Map<Integer, List<Double>> out = new LinkedHashMap<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT user_id, probability FROM ml_predictions");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>()).add(rs.getDouble(2));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load predictions: " + e.getMessage(), e);
        }
        return out;
    }

    /** Distinct colleges among the participants with saved predictions. */
    public int predictedCollegeCount() {
        String sql = "SELECT COUNT(DISTINCT u.college_id) FROM users u " +
                     "WHERE u.user_id IN (SELECT DISTINCT user_id FROM ml_predictions)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to count colleges: " + e.getMessage(), e);
        }
    }
}
