package com.festaura.dao;

import com.festaura.util.DBConnection;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Income, expenses and sponsor contributions (Feature 18). */
public class FinanceDAO {

    public record CategoryTotal(String category, BigDecimal amount) {
    }

    public record EventFees(String event, int payments, BigDecimal amount) {
    }

    public record SponsorTotal(String company, String tier, BigDecimal amount) {
    }

    /** Income or expense totals by category for the fest; {@code type} is INCOME or EXPENSE. */
    public List<CategoryTotal> totalsByCategory(int festId, String type) {
        String sql = "SELECT COALESCE(category, 'Other'), SUM(amount) FROM transactions WHERE fest_id = ? AND type = ? " +
                     "GROUP BY COALESCE(category, 'Other') ORDER BY SUM(amount) DESC";
        List<CategoryTotal> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            ps.setString(2, type);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new CategoryTotal(rs.getString(1), rs.getBigDecimal(2)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load " + type.toLowerCase() + ": " + e.getMessage(), e);
        }
        return out;
    }

    /** Paid registration fees per event, biggest first. */
    public List<EventFees> feesPerEvent(int festId, int limit) {
        String sql = "SELECT e.name, COUNT(*), SUM(p.amount) FROM payments p JOIN events e ON e.event_id = p.event_id " +
                     "WHERE e.fest_id = ? AND p.payment_status = 'PAID' GROUP BY e.event_id, e.name " +
                     "ORDER BY SUM(p.amount) DESC LIMIT ?";
        List<EventFees> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new EventFees(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load fees: " + e.getMessage(), e);
        }
        return out;
    }

    public List<SponsorTotal> sponsorTotals(int festId) {
        String sql = "SELECT s.company_name, s.tier, SUM(sa.amount) FROM sponsorship_amounts sa " +
                     "JOIN sponsors s ON s.sponsor_id = sa.sponsor_id WHERE sa.fest_id = ? " +
                     "GROUP BY s.sponsor_id, s.company_name, s.tier ORDER BY SUM(sa.amount) DESC";
        List<SponsorTotal> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new SponsorTotal(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load sponsors: " + e.getMessage(), e);
        }
        return out;
    }

    public List<String> sponsorNames() {
        List<String> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT company_name FROM sponsors ORDER BY company_name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(rs.getString(1));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load sponsors: " + e.getMessage(), e);
        }
        return out;
    }

    public void addExpense(int festId, String category, BigDecimal amount, String description) {
        String sql = "INSERT INTO transactions (fest_id, type, category, amount, description) VALUES (?, 'EXPENSE', ?, ?, ?)";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, festId);
            ps.setString(2, category);
            ps.setBigDecimal(3, amount);
            ps.setString(4, description);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save expense: " + e.getMessage(), e);
        }
    }

    /** Records the contribution for the sponsor (created on first use) and the matching income row, atomically. */
    public void addSponsorship(int festId, String company, String tier, BigDecimal amount, String notes) {
        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int sponsorId = findOrCreateSponsor(conn, company, tier);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO sponsorship_amounts (sponsor_id, fest_id, amount, payment_date, notes) VALUES (?, ?, ?, CURRENT_DATE, ?)")) {
                    ps.setInt(1, sponsorId);
                    ps.setInt(2, festId);
                    ps.setBigDecimal(3, amount);
                    ps.setString(4, notes);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO transactions (fest_id, type, category, amount, description) VALUES (?, 'INCOME', 'Sponsorship', ?, ?)")) {
                    ps.setInt(1, festId);
                    ps.setBigDecimal(2, amount);
                    ps.setString(3, "Sponsor: " + company);
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save sponsorship: " + e.getMessage(), e);
        }
    }

    private static int findOrCreateSponsor(Connection conn, String company, String tier) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT sponsor_id FROM sponsors WHERE company_name = ?")) {
            ps.setString(1, company);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO sponsors (company_name, tier) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, company);
            ps.setString(2, tier);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }
}
