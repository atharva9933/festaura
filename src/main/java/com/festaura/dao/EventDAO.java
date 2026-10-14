package com.festaura.dao;

import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.TeamType;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public class EventDAO {

    private static final String SELECT_BASE =
            "SELECT e.*, ec.category_name, v.venue_name, ss.slot_date, ss.start_time, ss.end_time, " +
            "(SELECT COUNT(*) FROM event_registrations r " +
            " WHERE r.event_id = e.event_id AND r.status = 'REGISTERED') AS registered_count " +
            "FROM events e " +
            "LEFT JOIN event_categories ec ON e.category_id = ec.category_id " +
            "LEFT JOIN schedule_slots ss ON e.event_id = ss.event_id " +
            "LEFT JOIN venues v ON ss.venue_id = v.venue_id ";

    public Event insert(Event event) {
        try (Connection conn = DBConnection.getConnection()) {
            insert(conn, event);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to create event: " + e.getMessage(), e);
        }
        return event;
    }

    /**
     * Inserts or updates the event and its schedule slot in one transaction.
     * Pass venueId == null to leave the event unscheduled (any existing slot is removed).
     */
    public Event save(Event event, Integer venueId, LocalDate date, LocalTime start, LocalTime end) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (event.getEventId() == 0) {
                    insert(conn, event);
                } else {
                    update(conn, event);
                }
                if (venueId == null) {
                    deleteSlot(conn, event.getEventId());
                } else {
                    upsertSlot(conn, event.getFestId(), event.getEventId(), venueId, date, start, end);
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save event: " + e.getMessage(), e);
        }
        return event;
    }

    /** Moves an event from {@code from} to {@code to}; false if its status was no longer {@code from}. */
    public boolean updateStatus(int eventId, EventStatus from, EventStatus to) {
        String sql = "UPDATE events SET status = ? WHERE event_id = ? AND status = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, to.name());
            ps.setInt(2, eventId);
            ps.setString(3, from.name());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to update event status: " + e.getMessage(), e);
        }
    }

    public Event findById(int eventId) {
        String sql = SELECT_BASE + "WHERE e.event_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch event: " + e.getMessage(), e);
        }
    }

    public List<Event> findAll() {
        return query(SELECT_BASE + "ORDER BY e.created_at DESC, e.event_id DESC", null);
    }

    public List<Event> findByCreator(int userId) {
        return query(SELECT_BASE + "WHERE e.created_by = ? ORDER BY e.created_at DESC, e.event_id DESC", userId);
    }

    public void delete(int eventId) {
        String sql = "DELETE FROM events WHERE event_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to delete event: " + e.getMessage(), e);
        }
    }

    private List<Event> query(String sql, Integer param) {
        List<Event> events = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param != null) ps.setInt(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    events.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch events: " + e.getMessage(), e);
        }
        return events;
    }

    private void insert(Connection conn, Event event) throws SQLException {
        String sql = "INSERT INTO events (fest_id, category_id, name, description, max_participants, " +
                     "team_type, min_team_size, max_team_size, entry_fee, rulebook_path, status, created_by) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindEditableFields(ps, event);
            EventStatus status = event.getStatus() == null ? EventStatus.DRAFT : event.getStatus();
            ps.setString(11, status.name());
            ps.setObject(12, event.getCreatedBy(), Types.INTEGER);
            ps.executeUpdate();
            event.setStatus(status);
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) event.setEventId(keys.getInt(1));
            }
        }
    }

    private void update(Connection conn, Event event) throws SQLException {
        String sql = "UPDATE events SET fest_id = ?, category_id = ?, name = ?, description = ?, " +
                     "max_participants = ?, team_type = ?, min_team_size = ?, max_team_size = ?, " +
                     "entry_fee = ?, rulebook_path = ? WHERE event_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bindEditableFields(ps, event);
            ps.setInt(11, event.getEventId());
            ps.executeUpdate();
        }
    }

    private void bindEditableFields(PreparedStatement ps, Event event) throws SQLException {
        ps.setInt(1, event.getFestId());
        ps.setObject(2, event.getCategoryId(), Types.INTEGER);
        ps.setString(3, event.getName());
        ps.setString(4, event.getDescription());
        ps.setInt(5, event.getMaxParticipants());
        ps.setString(6, (event.getTeamType() == null ? TeamType.SOLO : event.getTeamType()).name());
        ps.setInt(7, event.getMinTeamSize());
        ps.setInt(8, event.getMaxTeamSize());
        ps.setBigDecimal(9, event.getEntryFee());
        ps.setString(10, event.getRulebookPath());
    }

    private void upsertSlot(Connection conn, int festId, int eventId, int venueId,
                            LocalDate date, LocalTime start, LocalTime end) throws SQLException {
        int scheduleId = findOrCreateSchedule(conn, festId);
        String sql = "INSERT INTO schedule_slots (schedule_id, event_id, venue_id, slot_date, start_time, end_time) " +
                     "VALUES (?, ?, ?, ?, ?, ?) " +
                     "ON DUPLICATE KEY UPDATE schedule_id = VALUES(schedule_id), venue_id = VALUES(venue_id), " +
                     "slot_date = VALUES(slot_date), start_time = VALUES(start_time), end_time = VALUES(end_time)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            ps.setInt(2, eventId);
            ps.setInt(3, venueId);
            ps.setDate(4, Date.valueOf(date));
            ps.setTime(5, Time.valueOf(start));
            ps.setTime(6, Time.valueOf(end));
            ps.executeUpdate();
        }
    }

    private void deleteSlot(Connection conn, int eventId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM schedule_slots WHERE event_id = ?")) {
            ps.setInt(1, eventId);
            ps.executeUpdate();
        }
    }

    private int findOrCreateSchedule(Connection conn, int festId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT schedule_id FROM schedules WHERE fest_id = ? ORDER BY version DESC LIMIT 1")) {
            ps.setInt(1, festId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO schedules (fest_id) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, festId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getInt(1);
            }
        }
        throw new SQLException("Could not create schedule for fest " + festId);
    }

    private Event mapRow(ResultSet rs) throws SQLException {
        Event e = new Event();
        e.setEventId(rs.getInt("event_id"));
        e.setFestId(rs.getInt("fest_id"));
        int categoryId = rs.getInt("category_id");
        e.setCategoryId(rs.wasNull() ? null : categoryId);
        e.setCategoryName(rs.getString("category_name"));
        e.setName(rs.getString("name"));
        e.setDescription(rs.getString("description"));
        e.setMaxParticipants(rs.getInt("max_participants"));
        String teamType = rs.getString("team_type");
        e.setTeamType(teamType == null ? TeamType.SOLO : TeamType.valueOf(teamType));
        e.setMinTeamSize(rs.getInt("min_team_size"));
        e.setMaxTeamSize(rs.getInt("max_team_size"));
        e.setEntryFee(rs.getBigDecimal("entry_fee"));
        e.setRulebookPath(rs.getString("rulebook_path"));
        String status = rs.getString("status");
        e.setStatus(status == null ? EventStatus.DRAFT : EventStatus.valueOf(status));
        int createdBy = rs.getInt("created_by");
        e.setCreatedBy(rs.wasNull() ? null : createdBy);
        java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
        if (createdAt != null) e.setCreatedAt(createdAt.toLocalDateTime());
        e.setVenueName(rs.getString("venue_name"));
        e.setRegisteredCount(rs.getInt("registered_count"));

        Date slotDate = rs.getDate("slot_date");
        if (slotDate != null) e.setSlotDate(slotDate.toLocalDate());

        Time startTime = rs.getTime("start_time");
        if (startTime != null) e.setStartTime(startTime.toLocalTime());

        Time endTime = rs.getTime("end_time");
        if (endTime != null) e.setEndTime(endTime.toLocalTime());

        return e;
    }
}
