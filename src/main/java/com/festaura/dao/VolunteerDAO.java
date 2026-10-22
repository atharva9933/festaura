package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Volunteer shifts with check-in and check-out (Feature 21). */
public class VolunteerDAO {

    public record Volunteer(int userId, String name) {
        @Override
        public String toString() {
            return name;
        }
    }

    public record Duty(int dutyId, int userId, String volunteer, String event, String venue,
                       LocalDateTime shiftStart, LocalDateTime shiftEnd, LocalDateTime checkIn, LocalDateTime checkOut) {
    }

    private static final String DUTY_SELECT =
            "SELECT d.duty_id, v.user_id, u.full_name, e.name, ve.venue_name, d.shift_start, d.shift_end, " +
            "d.check_in_time, d.check_out_time FROM volunteer_duties d " +
            "JOIN volunteers v ON v.volunteer_id = d.volunteer_id JOIN users u ON u.user_id = v.user_id " +
            "LEFT JOIN events e ON e.event_id = d.event_id LEFT JOIN venues ve ON ve.venue_id = d.venue_id ";

    public List<Volunteer> volunteers() {
        String sql = "SELECT u.user_id, u.full_name FROM users u JOIN roles r ON r.role_id = u.role_id " +
                     "WHERE r.role_name = 'VOLUNTEER' ORDER BY u.full_name";
        List<Volunteer> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(new Volunteer(rs.getInt(1), rs.getString(2)));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load volunteers: " + e.getMessage(), e);
        }
        return out;
    }

    public List<Duty> allDuties() {
        return query(DUTY_SELECT + "ORDER BY d.shift_start, u.full_name", null);
    }

    public List<Duty> dutiesFor(int userId) {
        return query(DUTY_SELECT + "WHERE v.user_id = ? ORDER BY d.shift_start", userId);
    }

    /** True when the volunteer already has a shift that overlaps [start, end). */
    public boolean overlaps(int userId, LocalDateTime start, LocalDateTime end) {
        String sql = "SELECT 1 FROM volunteer_duties d JOIN volunteers v ON v.volunteer_id = d.volunteer_id " +
                     "WHERE v.user_id = ? AND d.shift_start < ? AND ? < d.shift_end LIMIT 1";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setTimestamp(2, Timestamp.valueOf(end));
            ps.setTimestamp(3, Timestamp.valueOf(start));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to check shifts: " + e.getMessage(), e);
        }
    }

    /** Creates the volunteers row on first use, then the duty (venue taken from the event's slot). */
    public int insertDuty(int userId, int eventId, LocalDateTime start, LocalDateTime end) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int volunteerId = volunteerId(conn, userId);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO volunteer_duties (volunteer_id, event_id, venue_id, shift_start, shift_end) " +
                        "VALUES (?, ?, (SELECT venue_id FROM schedule_slots WHERE event_id = ?), ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, volunteerId);
                    ps.setInt(2, eventId);
                    ps.setInt(3, eventId);
                    ps.setTimestamp(4, Timestamp.valueOf(start));
                    ps.setTimestamp(5, Timestamp.valueOf(end));
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        int id = keys.getInt(1);
                        conn.commit();
                        return id;
                    }
                }
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to assign duty: " + e.getMessage(), e);
        }
    }

    public boolean deleteDuty(int dutyId) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM volunteer_duties WHERE duty_id = ?")) {
            ps.setInt(1, dutyId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to remove duty: " + e.getMessage(), e);
        }
    }

    /** Only the owner can check in, and only once. */
    public boolean checkIn(int dutyId, int userId, LocalDateTime when) {
        String sql = "UPDATE volunteer_duties d JOIN volunteers v ON v.volunteer_id = d.volunteer_id " +
                     "SET d.check_in_time = ? WHERE d.duty_id = ? AND v.user_id = ? AND d.check_in_time IS NULL";
        return update(sql, when, dutyId, userId);
    }

    /** Only after a check-in, and only once. */
    public boolean checkOut(int dutyId, int userId, LocalDateTime when) {
        String sql = "UPDATE volunteer_duties d JOIN volunteers v ON v.volunteer_id = d.volunteer_id " +
                     "SET d.check_out_time = ? WHERE d.duty_id = ? AND v.user_id = ? " +
                     "AND d.check_in_time IS NOT NULL AND d.check_out_time IS NULL";
        return update(sql, when, dutyId, userId);
    }

    private boolean update(String sql, LocalDateTime when, int dutyId, int userId) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.valueOf(when));
            ps.setInt(2, dutyId);
            ps.setInt(3, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to update duty: " + e.getMessage(), e);
        }
    }

    private static int volunteerId(Connection conn, int userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT volunteer_id FROM volunteers WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO volunteers (user_id) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    private List<Duty> query(String sql, Integer userId) {
        List<Duty> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (userId != null) ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Duty(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5),
                            time(rs, 6), time(rs, 7), time(rs, 8), time(rs, 9)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load duties: " + e.getMessage(), e);
        }
        return out;
    }

    private static LocalDateTime time(ResultSet rs, int col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toLocalDateTime();
    }
}
