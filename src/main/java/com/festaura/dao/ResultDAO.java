package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Scores, declared results and issued certificates. */
public class ResultDAO {

    /** One registrant with the judges' scores so far; {@code average} and {@code myScore} are null when unscored. */
    public record ScoreRow(int userId, String name, String college, Double average, Double myScore, int judges) {
    }

    /** A declared winner with what the result mail and certificate need. */
    public record Winner(int resultId, int position, int userId, String name, String email, String college) {
    }

    public record CertificateInfo(String code, String holder, String event, int position, LocalDateTime issuedAt) {
    }

    public List<ScoreRow> scoreboard(int eventId, int judgeId) {
        String sql = "SELECT u.user_id, u.full_name, c.college_name, AVG(s.score_value), " +
                     "AVG(CASE WHEN s.judge_id = ? THEN s.score_value END), COUNT(DISTINCT s.judge_id) " +
                     "FROM event_registrations r JOIN users u ON u.user_id = r.user_id " +
                     "LEFT JOIN colleges c ON c.college_id = u.college_id " +
                     "LEFT JOIN scores s ON s.event_id = r.event_id AND s.user_id = r.user_id " +
                     "WHERE r.event_id = ? AND r.status = 'REGISTERED' " +
                     "GROUP BY u.user_id, u.full_name, c.college_name " +
                     "ORDER BY AVG(s.score_value) IS NULL, AVG(s.score_value) DESC, u.full_name";
        List<ScoreRow> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, judgeId);
            ps.setInt(2, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new ScoreRow(rs.getInt(1), rs.getString(2), rs.getString(3),
                            nullableDouble(rs, 4), nullableDouble(rs, 5), rs.getInt(6)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load scoreboard: " + e.getMessage(), e);
        }
        return out;
    }

    /** True when the participant holds an active registration for the event. */
    public boolean isRegistered(int eventId, int userId) {
        String sql = "SELECT 1 FROM event_registrations WHERE event_id = ? AND user_id = ? AND status = 'REGISTERED'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to check registration: " + e.getMessage(), e);
        }
    }

    /** One score per judge per participant: updates the judge's earlier score or inserts a new one. */
    public void saveScore(int eventId, int judgeId, int userId, BigDecimal score, String remarks) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int updated;
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE scores SET score_value = ?, remarks = ?, submitted_at = NOW() " +
                        "WHERE event_id = ? AND judge_id = ? AND user_id = ?")) {
                    ps.setBigDecimal(1, score);
                    ps.setString(2, remarks);
                    ps.setInt(3, eventId);
                    ps.setInt(4, judgeId);
                    ps.setInt(5, userId);
                    updated = ps.executeUpdate();
                }
                if (updated == 0) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO scores (event_id, judge_id, user_id, score_value, remarks) VALUES (?, ?, ?, ?, ?)")) {
                        ps.setInt(1, eventId);
                        ps.setInt(2, judgeId);
                        ps.setInt(3, userId);
                        ps.setBigDecimal(4, score);
                        ps.setString(5, remarks);
                        ps.executeUpdate();
                    }
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save score: " + e.getMessage(), e);
        }
    }

    public boolean hasResults(int eventId) {
        String sql = "SELECT 1 FROM results WHERE event_id = ? LIMIT 1";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to check results: " + e.getMessage(), e);
        }
    }

    /**
     * Atomically moves the event from Ongoing to Results Declared and stores the positions.
     *
     * @param positionByUser userId -> position
     * @return the stored winners, or null when the event was no longer Ongoing
     */
    public List<Winner> declare(int eventId, int declaredBy, Map<Integer, Integer> positionByUser) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE events SET status = 'RESULTS_DECLARED' WHERE event_id = ? AND status = 'ONGOING'")) {
                    ps.setInt(1, eventId);
                    if (ps.executeUpdate() != 1) {
                        conn.rollback();
                        return null;
                    }
                }
                Map<Integer, Integer> resultIds = new LinkedHashMap<>();
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO results (event_id, position, user_id, declared_by) VALUES (?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    for (var e : positionByUser.entrySet()) {
                        ps.setInt(1, eventId);
                        ps.setInt(2, e.getValue());
                        ps.setInt(3, e.getKey());
                        ps.setInt(4, declaredBy);
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            keys.next();
                            resultIds.put(e.getKey(), keys.getInt(1));
                        }
                    }
                }
                conn.commit();
                return winners(eventId);
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to declare results: " + e.getMessage(), e);
        }
    }

    public List<Winner> winners(int eventId) {
        String sql = "SELECT r.result_id, r.position, u.user_id, u.full_name, u.email, c.college_name " +
                     "FROM results r JOIN users u ON u.user_id = r.user_id " +
                     "LEFT JOIN colleges c ON c.college_id = u.college_id WHERE r.event_id = ? ORDER BY r.position, u.full_name";
        List<Winner> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Winner(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load winners: " + e.getMessage(), e);
        }
        return out;
    }

    public void insertCertificate(int resultId, int userId, String code, String pdfPath) {
        String sql = "INSERT INTO certificates (result_id, user_id, certificate_code, pdf_path) VALUES (?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, resultId);
            ps.setInt(2, userId);
            ps.setString(3, code);
            ps.setString(4, pdfPath);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save certificate: " + e.getMessage(), e);
        }
    }

    public CertificateInfo findCertificate(String code) {
        String sql = "SELECT c.certificate_code, u.full_name, e.name, r.position, c.issued_at FROM certificates c " +
                     "JOIN results r ON r.result_id = c.result_id JOIN users u ON u.user_id = c.user_id " +
                     "JOIN events e ON e.event_id = r.event_id WHERE c.certificate_code = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                Timestamp issued = rs.getTimestamp(5);
                return new CertificateInfo(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        issued == null ? null : issued.toLocalDateTime());
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to look up certificate: " + e.getMessage(), e);
        }
    }

    private static Double nullableDouble(ResultSet rs, int col) throws SQLException {
        double v = rs.getDouble(col);
        return rs.wasNull() ? null : v;
    }
}
