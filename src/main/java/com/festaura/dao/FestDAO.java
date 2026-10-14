package com.festaura.dao;

import com.festaura.model.Fest;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class FestDAO {

    public List<Fest> findAll() {
        List<Fest> fests = new ArrayList<>();
        String sql = "SELECT * FROM fests ORDER BY start_date DESC, fest_id DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                fests.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch fests: " + e.getMessage(), e);
        }
        return fests;
    }

    public Fest findById(int festId) {
        String sql = "SELECT * FROM fests WHERE fest_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch fest: " + e.getMessage(), e);
        }
    }

    private Fest mapRow(ResultSet rs) throws SQLException {
        Fest f = new Fest();
        f.setFestId(rs.getInt("fest_id"));
        f.setFestName(rs.getString("fest_name"));
        f.setTheme(rs.getString("theme"));
        Date start = rs.getDate("start_date");
        if (start != null) f.setStartDate(start.toLocalDate());
        Date end = rs.getDate("end_date");
        if (end != null) f.setEndDate(end.toLocalDate());
        f.setStatus(rs.getString("status"));
        return f;
    }
}
