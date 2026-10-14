package com.festaura.live;

import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Helpers for tests that talk to the real festaura_db through DBConnection (credentials never touched here).
 * Every row such tests create is named TEST_..., and cleanup only ever deletes rows by id or exact TEST_ name.
 */
final class LiveDb {

    /** Tables whose row counts must be identical before and after a live test. */
    static final String[] WATCHED_TABLES = {
            "colleges", "users", "coordinators", "fests", "venues", "events", "schedules", "schedule_slots",
            "event_registrations", "entry_logs", "email_logs", "face_encodings", "teams", "results",
            "certificates", "notifications", "payments"};

    private LiveDb() {
    }

    /** True when DBConnection can open a connection (false on any failure, including missing config). */
    static boolean available() {
        try (Connection c = DBConnection.getConnection()) {
            return c.isValid(5);
        } catch (Throwable t) {
            return false;
        }
    }

    static int exec(String sql, Object... args) throws SQLException {
        try (Connection c = DBConnection.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            return ps.executeUpdate();
        }
    }

    static int count(String sql, Object... args) throws SQLException {
        try (Connection c = DBConnection.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    static String string(String sql, Object... args) throws SQLException {
        try (Connection c = DBConnection.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** INSERT that returns the generated key. */
    static int insert(String sql, Object... args) throws SQLException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, args);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    static Map<String, Integer> snapshot() throws SQLException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String t : WATCHED_TABLES) counts.put(t, count("SELECT COUNT(*) FROM " + t));
        return counts;
    }

    /** Guards every delete: refuses anything that is not one of our TEST_ rows. */
    static String requireTestName(String name) {
        if (name == null || !name.regionMatches(true, 0, "TEST_", 0, 5)) {
            throw new IllegalStateException("Refusing to touch a row that is not TEST_-prefixed: " + name);
        }
        return name;
    }

    private static void bind(PreparedStatement ps, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
    }
}
