package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Read-only aggregate queries behind FestAura Pulse (analytics, leaderboard, heatmap). */
public class PulseDAO {

    public record DayCount(LocalDate day, int registrations) {
    }

    /** Raw leaderboard inputs for one college; points are worked out in the service. */
    public record CollegeRow(String college, int participants, int registrations, int attended,
                             int firsts, int seconds, int thirds) {
    }

    public record LiveCounts(int registrations, int entriesGranted, int entriesDenied, int entriesLastHour) {
    }

    public record EventFill(String event, int registered, int capacity) {
    }

    public record SlotLoad(String venue, LocalDate date, LocalTime start, int registrations) {
    }

    /** The LIVE fest with the latest start, else the most recently created fest; null when there are no fests. */
    public Integer currentFestId() {
        String sql = "SELECT fest_id FROM fests ORDER BY (status = 'LIVE') DESC, start_date DESC, fest_id DESC LIMIT 1";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : null;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to find current fest: " + e.getMessage(), e);
        }
    }

    public List<DayCount> registrationsPerDay(int festId) {
        String sql = "SELECT DATE(r.registered_at) AS d, COUNT(*) FROM event_registrations r " +
                     "JOIN events e ON e.event_id = r.event_id " +
                     "WHERE e.fest_id = ? AND r.status = 'REGISTERED' GROUP BY d ORDER BY d";
        List<DayCount> out = new ArrayList<>();
        query(sql, festId, rs -> out.add(new DayCount(rs.getDate(1).toLocalDate(), rs.getInt(2))));
        return out;
    }

    public List<CollegeRow> collegeStats(int festId) {
        String sql = "SELECT c.college_name, " +
                "(SELECT COUNT(DISTINCT r.user_id) FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
                "  JOIN users u ON u.user_id = r.user_id WHERE u.college_id = c.college_id AND e.fest_id = ? AND r.status = 'REGISTERED'), " +
                "(SELECT COUNT(*) FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
                "  JOIN users u ON u.user_id = r.user_id WHERE u.college_id = c.college_id AND e.fest_id = ? AND r.status = 'REGISTERED'), " +
                "(SELECT COUNT(DISTINCT el.user_id, el.event_id) FROM entry_logs el JOIN events e ON e.event_id = el.event_id " +
                "  JOIN users u ON u.user_id = el.user_id WHERE u.college_id = c.college_id AND e.fest_id = ? AND el.result = 'GRANTED'), " +
                "(SELECT COUNT(*) FROM results rs JOIN events e ON e.event_id = rs.event_id " +
                "  JOIN users u ON u.user_id = COALESCE(rs.user_id, (SELECT MIN(tm.user_id) FROM team_members tm WHERE tm.team_id = rs.team_id)) " +
                "  WHERE u.college_id = c.college_id AND e.fest_id = ? AND rs.position = 1), " +
                "(SELECT COUNT(*) FROM results rs JOIN events e ON e.event_id = rs.event_id " +
                "  JOIN users u ON u.user_id = COALESCE(rs.user_id, (SELECT MIN(tm.user_id) FROM team_members tm WHERE tm.team_id = rs.team_id)) " +
                "  WHERE u.college_id = c.college_id AND e.fest_id = ? AND rs.position = 2), " +
                "(SELECT COUNT(*) FROM results rs JOIN events e ON e.event_id = rs.event_id " +
                "  JOIN users u ON u.user_id = COALESCE(rs.user_id, (SELECT MIN(tm.user_id) FROM team_members tm WHERE tm.team_id = rs.team_id)) " +
                "  WHERE u.college_id = c.college_id AND e.fest_id = ? AND rs.position = 3) " +
                "FROM colleges c";
        List<CollegeRow> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 1; i <= 6; i++) ps.setInt(i, festId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new CollegeRow(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4),
                            rs.getInt(5), rs.getInt(6), rs.getInt(7)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load college stats: " + e.getMessage(), e);
        }
        return out;
    }

    public LiveCounts liveCounts(int festId) {
        String sql = "SELECT " +
                "(SELECT COUNT(*) FROM event_registrations r JOIN events e ON e.event_id = r.event_id " +
                "  WHERE e.fest_id = ? AND r.status = 'REGISTERED'), " +
                "(SELECT COUNT(*) FROM entry_logs el JOIN events e ON e.event_id = el.event_id WHERE e.fest_id = ? AND el.result = 'GRANTED'), " +
                "(SELECT COUNT(*) FROM entry_logs el JOIN events e ON e.event_id = el.event_id WHERE e.fest_id = ? AND el.result = 'DENIED'), " +
                "(SELECT COUNT(*) FROM entry_logs el JOIN events e ON e.event_id = el.event_id WHERE e.fest_id = ? " +
                "  AND el.result = 'GRANTED' AND el.entry_time >= NOW() - INTERVAL 1 HOUR)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 1; i <= 4; i++) ps.setInt(i, festId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return new LiveCounts(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load live counts: " + e.getMessage(), e);
        }
    }

    /** Most-filled events first. */
    public List<EventFill> eventFill(int festId, int limit) {
        String sql = "SELECT e.name, COUNT(r.registration_id), COALESCE(e.max_participants, 0) FROM events e " +
                     "LEFT JOIN event_registrations r ON r.event_id = e.event_id AND r.status = 'REGISTERED' " +
                     "WHERE e.fest_id = ? AND e.status <> 'DRAFT' GROUP BY e.event_id, e.name, e.max_participants " +
                     "ORDER BY COUNT(r.registration_id) DESC, e.name LIMIT ?";
        List<EventFill> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new EventFill(rs.getString(1), rs.getInt(2), rs.getInt(3)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load event fill: " + e.getMessage(), e);
        }
        return out;
    }

    /** Registrations per scheduled slot, for the venue x time heatmap. */
    public List<SlotLoad> slotLoads(int festId) {
        String sql = "SELECT v.venue_name, ss.slot_date, ss.start_time, COUNT(r.registration_id) FROM schedule_slots ss " +
                     "JOIN events e ON e.event_id = ss.event_id JOIN venues v ON v.venue_id = ss.venue_id " +
                     "LEFT JOIN event_registrations r ON r.event_id = e.event_id AND r.status = 'REGISTERED' " +
                     "WHERE e.fest_id = ? AND e.status <> 'DRAFT' " +
                     "GROUP BY ss.slot_id, v.venue_name, ss.slot_date, ss.start_time";
        List<SlotLoad> out = new ArrayList<>();
        query(sql, festId, rs -> {
            Date d = rs.getDate(2);
            out.add(new SlotLoad(rs.getString(1), d.toLocalDate(), rs.getTime(3).toLocalTime(), rs.getInt(4)));
        });
        return out;
    }

    private interface RowReader {
        void read(ResultSet rs) throws SQLException;
    }

    private void query(String sql, int festId, RowReader reader) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) reader.read(rs);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load analytics: " + e.getMessage(), e);
        }
    }
}
