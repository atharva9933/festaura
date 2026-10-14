package com.festaura.dao;

import com.festaura.model.College;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class CollegeDAO {

    public College insert(College college) {
        String sql = "INSERT INTO colleges (college_name, city, affiliation, coordinator_contact, max_participants_per_event) " +
                     "VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, college.getCollegeName());
            ps.setString(2, college.getCity());
            ps.setString(3, college.getAffiliation());
            ps.setString(4, college.getCoordinatorContact());
            ps.setInt(5, college.getMaxParticipantsPerEvent());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    college.setCollegeId(keys.getInt(1));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to insert college: " + e.getMessage(), e);
        }
        return college;
    }

    public List<College> findAll() {
        List<College> colleges = new ArrayList<>();
        String sql = "SELECT * FROM colleges ORDER BY college_name";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                colleges.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch colleges: " + e.getMessage(), e);
        }
        return colleges;
    }

    public College findById(int collegeId) {
        String sql = "SELECT * FROM colleges WHERE college_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, collegeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch college: " + e.getMessage(), e);
        }
        return null;
    }

    public int countParticipants(int collegeId) {
        String sql = "SELECT COUNT(*) FROM users u JOIN roles r ON u.role_id = r.role_id " +
                     "WHERE u.college_id = ? AND r.role_name = 'PARTICIPANT'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, collegeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to count participants: " + e.getMessage(), e);
        }
        return 0;
    }

    public void delete(int collegeId) {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM colleges WHERE college_id = ?")) {
            ps.setInt(1, collegeId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to delete college: " + e.getMessage(), e);
        }
    }

    private College mapRow(ResultSet rs) throws SQLException {
        College c = new College();
        c.setCollegeId(rs.getInt("college_id"));
        c.setCollegeName(rs.getString("college_name"));
        c.setCity(rs.getString("city"));
        c.setAffiliation(rs.getString("affiliation"));
        c.setCoordinatorContact(rs.getString("coordinator_contact"));
        c.setLogoPath(rs.getString("logo_path"));
        c.setMaxParticipantsPerEvent(rs.getInt("max_participants_per_event"));
        return c;
    }
}
