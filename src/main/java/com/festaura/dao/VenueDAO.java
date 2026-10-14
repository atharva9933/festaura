package com.festaura.dao;

import com.festaura.model.Venue;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class VenueDAO {

    public List<Venue> findByFest(int festId) {
        List<Venue> venues = new ArrayList<>();
        String sql = "SELECT * FROM venues WHERE fest_id = ? ORDER BY venue_name";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    venues.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch venues: " + e.getMessage(), e);
        }
        return venues;
    }

    /** Returns the venue with this name in the fest, creating it if it doesn't exist yet. */
    public Venue findOrCreate(int festId, String venueName) {
        String select = "SELECT * FROM venues WHERE fest_id = ? AND venue_name = ?";
        String insert = "INSERT INTO venues (fest_id, venue_name) VALUES (?, ?)";
        try (Connection conn = DBConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(select)) {
                ps.setInt(1, festId);
                ps.setString(2, venueName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return mapRow(rs);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(insert, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, festId);
                ps.setString(2, venueName);
                ps.executeUpdate();
                Venue v = new Venue();
                v.setFestId(festId);
                v.setVenueName(venueName);
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) v.setVenueId(keys.getInt(1));
                }
                return v;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save venue: " + e.getMessage(), e);
        }
    }

    private Venue mapRow(ResultSet rs) throws SQLException {
        Venue v = new Venue();
        v.setVenueId(rs.getInt("venue_id"));
        v.setFestId(rs.getInt("fest_id"));
        v.setVenueName(rs.getString("venue_name"));
        v.setLocation(rs.getString("location"));
        int capacity = rs.getInt("capacity");
        v.setCapacity(rs.wasNull() ? null : capacity);
        return v;
    }
}
