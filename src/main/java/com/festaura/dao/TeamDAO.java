package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Teams, members and join requests (Feature 3: cross-college team matching). */
public class TeamDAO {

    public enum Outcome {
        OK, TEAM_FULL, ALREADY_IN_TEAM, NOT_REGISTERED, NOT_PENDING
    }

    /** A team event the participant is registered for. */
    public record TeamEvent(int eventId, String name, int minTeamSize, int maxTeamSize) {
        @Override
        public String toString() {
            return name;
        }
    }

    public record TeamRow(int teamId, String teamName, String captain, int captainId, int members) {
    }

    public record Seeker(int userId, String name, String college) {
    }

    public record RequestRow(int requestId, int teamId, String teamName, String eventName, String requester,
                             String college) {
    }

    /** Everything needed to act on a request. */
    public record RequestInfo(int requestId, int teamId, int eventId, int requesterId, int captainId,
                              String status, String teamName, String eventName, int maxTeamSize) {
    }

    public List<TeamEvent> teamEventsFor(int userId) {
        String sql = "SELECT e.event_id, e.name, e.min_team_size, e.max_team_size FROM event_registrations r " +
                     "JOIN events e ON e.event_id = r.event_id WHERE r.user_id = ? AND r.status = 'REGISTERED' " +
                     "AND e.team_type <> 'SOLO' ORDER BY e.name";
        List<TeamEvent> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new TeamEvent(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getInt(4)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load team events: " + e.getMessage(), e);
        }
        return out;
    }

    public List<TeamRow> teamsForEvent(int eventId) {
        String sql = "SELECT t.team_id, t.team_name, u.full_name, t.created_by, COUNT(tm.user_id) FROM teams t " +
                     "JOIN users u ON u.user_id = t.created_by LEFT JOIN team_members tm ON tm.team_id = t.team_id " +
                     "WHERE t.event_id = ? GROUP BY t.team_id, t.team_name, u.full_name, t.created_by ORDER BY t.team_name";
        List<TeamRow> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new TeamRow(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load teams: " + e.getMessage(), e);
        }
        return out;
    }

    /** Registered participants of the event that are not in any team yet. */
    public List<Seeker> lookingForTeam(int eventId) {
        String sql = "SELECT u.user_id, u.full_name, c.college_name FROM event_registrations r " +
                     "JOIN users u ON u.user_id = r.user_id LEFT JOIN colleges c ON c.college_id = u.college_id " +
                     "WHERE r.event_id = ? AND r.status = 'REGISTERED' AND r.team_id IS NULL ORDER BY u.full_name";
        List<Seeker> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new Seeker(rs.getInt(1), rs.getString(2), rs.getString(3)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load participants: " + e.getMessage(), e);
        }
        return out;
    }

    public Integer teamIdOf(int eventId, int userId) {
        String sql = "SELECT tm.team_id FROM team_members tm JOIN teams t ON t.team_id = tm.team_id " +
                     "WHERE t.event_id = ? AND tm.user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, eventId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to check team: " + e.getMessage(), e);
        }
    }

    /** Creates the team with its creator as first member and links the creator's registration. */
    public int createTeam(int eventId, String name, int creatorId) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int teamId;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO teams (event_id, team_name, created_by) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, eventId);
                    ps.setString(2, name);
                    ps.setInt(3, creatorId);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        teamId = keys.getInt(1);
                    }
                }
                addMember(conn, teamId, eventId, creatorId);
                conn.commit();
                return teamId;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to create team: " + e.getMessage(), e);
        }
    }

    public boolean hasPendingRequest(int teamId, int userId) {
        String sql = "SELECT 1 FROM team_requests WHERE team_id = ? AND requesting_user_id = ? AND status = 'PENDING'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, teamId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to check requests: " + e.getMessage(), e);
        }
    }

    public void insertRequest(int teamId, int userId) {
        String sql = "INSERT INTO team_requests (team_id, requesting_user_id) VALUES (?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, teamId);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to send request: " + e.getMessage(), e);
        }
    }

    public List<RequestRow> pendingForCaptain(int captainId) {
        String sql = "SELECT r.request_id, t.team_id, t.team_name, e.name, u.full_name, c.college_name FROM team_requests r " +
                     "JOIN teams t ON t.team_id = r.team_id JOIN events e ON e.event_id = t.event_id " +
                     "JOIN users u ON u.user_id = r.requesting_user_id LEFT JOIN colleges c ON c.college_id = u.college_id " +
                     "WHERE t.created_by = ? AND r.status = 'PENDING' ORDER BY r.created_at";
        List<RequestRow> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, captainId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new RequestRow(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getString(6)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load requests: " + e.getMessage(), e);
        }
        return out;
    }

    public RequestInfo findRequest(int requestId) {
        String sql = "SELECT r.request_id, t.team_id, t.event_id, r.requesting_user_id, t.created_by, r.status, " +
                     "t.team_name, e.name, e.max_team_size FROM team_requests r JOIN teams t ON t.team_id = r.team_id " +
                     "JOIN events e ON e.event_id = t.event_id WHERE r.request_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new RequestInfo(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getString(6), rs.getString(7), rs.getString(8), rs.getInt(9));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load request: " + e.getMessage(), e);
        }
    }

    /** Accepts atomically: the team row is locked so two accepts can't overfill it. */
    public Outcome accept(int requestId) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Outcome outcome = acceptLocked(conn, requestId);
                if (outcome == Outcome.OK) conn.commit(); else conn.rollback();
                return outcome;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to accept request: " + e.getMessage(), e);
        }
    }

    private Outcome acceptLocked(Connection conn, int requestId) throws SQLException {
        int teamId;
        int eventId;
        int requester;
        int max;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT r.team_id, t.event_id, r.requesting_user_id, e.max_team_size, r.status FROM team_requests r " +
                "JOIN teams t ON t.team_id = r.team_id JOIN events e ON e.event_id = t.event_id " +
                "WHERE r.request_id = ? FOR UPDATE")) {
            ps.setInt(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !"PENDING".equals(rs.getString(5))) return Outcome.NOT_PENDING;
                teamId = rs.getInt(1);
                eventId = rs.getInt(2);
                requester = rs.getInt(3);
                max = rs.getInt(4);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT team_id FROM teams WHERE team_id = ? FOR UPDATE")) {
            ps.setInt(1, teamId);
            ps.executeQuery().close();
        }
        if (count(conn, "SELECT COUNT(*) FROM team_members WHERE team_id = ?", teamId) >= max) return Outcome.TEAM_FULL;
        if (count(conn, "SELECT COUNT(*) FROM team_members tm JOIN teams t ON t.team_id = tm.team_id " +
                        "WHERE t.event_id = ? AND tm.user_id = ?", eventId, requester) > 0) return Outcome.ALREADY_IN_TEAM;
        if (count(conn, "SELECT COUNT(*) FROM event_registrations WHERE event_id = ? AND user_id = ? AND status = 'REGISTERED'",
                eventId, requester) == 0) return Outcome.NOT_REGISTERED;

        addMember(conn, teamId, eventId, requester);
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE team_requests SET status = CASE WHEN request_id = ? THEN 'ACCEPTED' ELSE 'REJECTED' END " +
                "WHERE requesting_user_id = ? AND status = 'PENDING' AND team_id IN (SELECT team_id FROM teams WHERE event_id = ?)")) {
            ps.setInt(1, requestId);
            ps.setInt(2, requester);
            ps.setInt(3, eventId);
            ps.executeUpdate();
        }
        return Outcome.OK;
    }

    public boolean reject(int requestId) {
        String sql = "UPDATE team_requests SET status = 'REJECTED' WHERE request_id = ? AND status = 'PENDING'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, requestId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to reject request: " + e.getMessage(), e);
        }
    }

    private static void addMember(Connection conn, int teamId, int eventId, int userId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO team_members (team_id, user_id) VALUES (?, ?)")) {
            ps.setInt(1, teamId);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE event_registrations SET team_id = ? WHERE event_id = ? AND user_id = ?")) {
            ps.setInt(1, teamId);
            ps.setInt(2, eventId);
            ps.setInt(3, userId);
            ps.executeUpdate();
        }
    }

    private static int count(Connection conn, String sql, int... args) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setInt(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
