package com.festaura.dao;

import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class RegistrationDAO {

    /** Outcome of an atomic registration attempt. */
    public enum Outcome {
        REGISTERED,
        EVENT_NOT_FOUND,
        NOT_OPEN,
        ALREADY_REGISTERED,
        EVENT_FULL,
        COLLEGE_LIMIT_REACHED
    }

    private static final String SELECT_BASE =
            "SELECT r.*, e.name AS event_name, e.status AS event_status, ec.category_name, " +
            "v.venue_name, ss.slot_date, u.full_name, u.email, c.college_name " +
            "FROM event_registrations r " +
            "JOIN events e ON r.event_id = e.event_id " +
            "JOIN users u ON r.user_id = u.user_id " +
            "LEFT JOIN colleges c ON u.college_id = c.college_id " +
            "LEFT JOIN event_categories ec ON e.category_id = ec.category_id " +
            "LEFT JOIN schedule_slots ss ON e.event_id = ss.event_id " +
            "LEFT JOIN venues v ON ss.venue_id = v.venue_id ";

    /**
     * Registers the user for the event inside one transaction. The event row is
     * locked first so two participants can't both take the last seat.
     *
     * @param collegeId     participant's college, or null
     * @param maxPerCollege the college's per-event limit (0 = no limit)
     */
    public Outcome register(int eventId, int userId, Integer collegeId, int maxPerCollege) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Outcome outcome = registerLocked(conn, eventId, userId, collegeId, maxPerCollege);
                if (outcome == Outcome.REGISTERED) conn.commit(); else conn.rollback();
                return outcome;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to register: " + e.getMessage(), e);
        }
    }

    private Outcome registerLocked(Connection conn, int eventId, int userId,
                                   Integer collegeId, int maxPerCollege) throws SQLException {
        int maxParticipants;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT status, max_participants FROM events WHERE event_id = ? FOR UPDATE")) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Outcome.EVENT_NOT_FOUND;
                if (!EventStatus.REG_OPEN.name().equals(rs.getString("status"))) return Outcome.NOT_OPEN;
                maxParticipants = rs.getInt("max_participants");
            }
        }
        if (Registration.REGISTERED.equals(findStatus(conn, eventId, userId))) {
            return Outcome.ALREADY_REGISTERED;
        }
        if (maxParticipants > 0 && countActive(conn, eventId, null) >= maxParticipants) {
            return Outcome.EVENT_FULL;
        }
        if (collegeId != null && maxPerCollege > 0 && countActive(conn, eventId, collegeId) >= maxPerCollege) {
            return Outcome.COLLEGE_LIMIT_REACHED;
        }
        String upsert = "INSERT INTO event_registrations (event_id, user_id, status) VALUES (?, ?, 'REGISTERED') " +
                        "ON DUPLICATE KEY UPDATE status = 'REGISTERED', registered_at = CURRENT_TIMESTAMP";
        try (PreparedStatement ps = conn.prepareStatement(upsert)) {
            ps.setInt(1, eventId);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
        return Outcome.REGISTERED;
    }

    /** Marks an active registration cancelled; false if there was none. */
    public boolean cancel(int eventId, int userId) {
        String sql = "UPDATE event_registrations SET status = 'CANCELLED' " +
                     "WHERE event_id = ? AND user_id = ? AND status = 'REGISTERED'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to cancel registration: " + e.getMessage(), e);
        }
    }

    /** REGISTERED, CANCELLED, or null when the user never registered. */
    public String findStatus(int eventId, int userId) {
        try (Connection conn = DBConnection.getConnection()) {
            return findStatus(conn, eventId, userId);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch registration: " + e.getMessage(), e);
        }
    }

    public List<Registration> findByUser(int userId) {
        return query(SELECT_BASE + "WHERE r.user_id = ? ORDER BY r.registered_at DESC", userId);
    }

    public List<Registration> findActiveByEvent(int eventId) {
        return query(SELECT_BASE + "WHERE r.event_id = ? AND r.status = 'REGISTERED' ORDER BY r.registered_at",
                eventId);
    }

    public List<Registration> findActiveByCollege(int collegeId) {
        return query(SELECT_BASE + "WHERE u.college_id = ? AND r.status = 'REGISTERED' " +
                     "ORDER BY e.name, u.full_name", collegeId);
    }

    public int countActive() {
        String sql = "SELECT COUNT(*) FROM event_registrations WHERE status = 'REGISTERED'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to count registrations: " + e.getMessage(), e);
        }
    }

    private String findStatus(Connection conn, int eventId, int userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT status FROM event_registrations WHERE event_id = ? AND user_id = ?")) {
            ps.setInt(1, eventId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private int countActive(Connection conn, int eventId, Integer collegeId) throws SQLException {
        String sql = collegeId == null
                ? "SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND status = 'REGISTERED'"
                : "SELECT COUNT(*) FROM event_registrations r JOIN users u ON r.user_id = u.user_id " +
                  "WHERE r.event_id = ? AND r.status = 'REGISTERED' AND u.college_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            if (collegeId != null) ps.setInt(2, collegeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private List<Registration> query(String sql, int param) {
        List<Registration> list = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch registrations: " + e.getMessage(), e);
        }
        return list;
    }

    private Registration mapRow(ResultSet rs) throws SQLException {
        Registration r = new Registration();
        r.setRegistrationId(rs.getInt("registration_id"));
        r.setEventId(rs.getInt("event_id"));
        r.setUserId(rs.getInt("user_id"));
        int teamId = rs.getInt("team_id");
        r.setTeamId(rs.wasNull() ? null : teamId);
        r.setStatus(rs.getString("status"));
        Timestamp at = rs.getTimestamp("registered_at");
        if (at != null) r.setRegisteredAt(at.toLocalDateTime());
        r.setEventName(rs.getString("event_name"));
        String eventStatus = rs.getString("event_status");
        r.setEventStatus(eventStatus == null ? EventStatus.DRAFT : EventStatus.valueOf(eventStatus));
        r.setCategoryName(rs.getString("category_name"));
        r.setVenueName(rs.getString("venue_name"));
        Date slotDate = rs.getDate("slot_date");
        if (slotDate != null) r.setSlotDate(slotDate.toLocalDate());
        r.setParticipantName(rs.getString("full_name"));
        r.setParticipantEmail(rs.getString("email"));
        r.setCollegeName(rs.getString("college_name"));
        return r;
    }
}
