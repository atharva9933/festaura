package com.festaura.dao;

import com.festaura.model.EventCategory;
import com.festaura.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class CategoryDAO {

    public List<EventCategory> findAll() {
        List<EventCategory> categories = new ArrayList<>();
        String sql = "SELECT category_id, category_name FROM event_categories ORDER BY category_id";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                categories.add(new EventCategory(rs.getInt(1), rs.getString(2)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch categories: " + e.getMessage(), e);
        }
        return categories;
    }
}
