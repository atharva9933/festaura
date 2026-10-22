package com.festaura.service;

import com.festaura.dao.FinanceDAO;
import com.festaura.dao.PulseDAO;
import com.festaura.model.Role;
import com.festaura.model.User;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Feature 18: revenue, expenses, sponsor contributions and break-even for the current fest. */
public class FinanceService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("100000000");

    public record Summary(List<FinanceDAO.CategoryTotal> income, List<FinanceDAO.CategoryTotal> expenses,
                          List<FinanceDAO.EventFees> topFees, List<FinanceDAO.SponsorTotal> sponsors,
                          BigDecimal totalIncome, BigDecimal totalExpenses, BigDecimal feesCollected,
                          BigDecimal sponsorshipIncome) {
        public BigDecimal net() {
            return totalIncome.subtract(totalExpenses);
        }

        public String breakEven() {
            return breakEvenMessage(net());
        }
    }

    private final FinanceDAO financeDAO;
    private final PulseDAO pulseDAO;

    public FinanceService() {
        this(new FinanceDAO(), new PulseDAO());
    }

    public FinanceService(FinanceDAO financeDAO, PulseDAO pulseDAO) {
        this.financeDAO = financeDAO;
        this.pulseDAO = pulseDAO;
    }

    /** Null when there is no fest yet. */
    public Summary summary(User actor) {
        requireAdmin(actor);
        Integer festId = pulseDAO.currentFestId();
        if (festId == null) return null;
        List<FinanceDAO.CategoryTotal> income = financeDAO.totalsByCategory(festId, "INCOME");
        List<FinanceDAO.CategoryTotal> expenses = financeDAO.totalsByCategory(festId, "EXPENSE");
        return new Summary(income, expenses, financeDAO.feesPerEvent(festId, 8), financeDAO.sponsorTotals(festId),
                sum(income), sum(expenses), of(income, "Registration Fee"), of(income, "Sponsorship"));
    }

    public List<String> sponsorNames(User actor) {
        requireAdmin(actor);
        return financeDAO.sponsorNames();
    }

    public void addExpense(User actor, String category, String amountText, String description) {
        requireAdmin(actor);
        String cat = category == null ? "" : category.trim();
        if (cat.isEmpty()) throw new ValidationException("Enter an expense category, for example Venue or Prizes.");
        BigDecimal amount = parseAmount(amountText);
        String desc = description == null || description.isBlank() ? null : description.trim();
        financeDAO.addExpense(requireFest(), cat, amount, desc);
    }

    public void addSponsorship(User actor, String company, String tier, String amountText, String notes) {
        requireAdmin(actor);
        String name = company == null ? "" : company.trim();
        if (name.isEmpty()) throw new ValidationException("Enter the sponsor's company name.");
        BigDecimal amount = parseAmount(amountText);
        String t = tier == null || tier.isBlank() ? null : tier.trim();
        String n = notes == null || notes.isBlank() ? null : notes.trim();
        financeDAO.addSponsorship(requireFest(), name, t, amount, n);
    }

    /** Parses a positive money amount with at most two decimals; accepts commas as thousands separators. */
    public static BigDecimal parseAmount(String text) {
        if (text == null || text.isBlank()) throw new ValidationException("Enter an amount.");
        BigDecimal value;
        try {
            value = new BigDecimal(text.trim().replace(",", ""));
        } catch (NumberFormatException e) {
            throw new ValidationException("Amount must be a number, for example 2500 or 2500.50.");
        }
        if (value.signum() <= 0) throw new ValidationException("Amount must be greater than zero.");
        if (value.compareTo(MAX_AMOUNT) > 0) throw new ValidationException("Amount is too large.");
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public static String breakEvenMessage(BigDecimal net) {
        if (net.signum() < 0) return "Fest needs Rs " + money(net.negate()) + " more to cover costs";
        if (net.signum() == 0) return "Income exactly covers costs";
        return "Costs are covered, with a surplus of Rs " + money(net);
    }

    public static String money(BigDecimal amount) {
        return String.format(java.util.Locale.ROOT, "%,.2f", amount);
    }

    private int requireFest() {
        Integer festId = pulseDAO.currentFestId();
        if (festId == null) throw new ValidationException("Create a fest first.");
        return festId;
    }

    private static BigDecimal sum(List<FinanceDAO.CategoryTotal> rows) {
        return rows.stream().map(FinanceDAO.CategoryTotal::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal of(List<FinanceDAO.CategoryTotal> rows, String category) {
        return rows.stream().filter(r -> r.category().equalsIgnoreCase(category))
                .map(FinanceDAO.CategoryTotal::amount).findFirst().orElse(BigDecimal.ZERO);
    }

    private static void requireAdmin(User actor) {
        if (actor == null || actor.getRole() != Role.SUPER_ADMIN) {
            throw new ValidationException("Only the Super Admin can view or change finances.");
        }
    }
}
