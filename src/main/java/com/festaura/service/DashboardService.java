package com.festaura.service;

import com.festaura.dao.StatsDAO;
import com.festaura.dao.UserDAO;
import com.festaura.model.Role;

import java.util.List;

/** Headline numbers for the Super Admin and Sponsor dashboards. */
public class DashboardService {

    public record Summary(int colleges, int participants, int events, int registrations) {
    }

    private final StatsDAO statsDAO;
    private final UserDAO userDAO;

    public DashboardService() {
        this(new StatsDAO(), new UserDAO());
    }

    public DashboardService(StatsDAO statsDAO, UserDAO userDAO) {
        this.statsDAO = statsDAO;
        this.userDAO = userDAO;
    }

    public Summary summary() {
        return new Summary(statsDAO.countColleges(), userDAO.countByRole(Role.PARTICIPANT),
                statsDAO.countPublishedEvents(), statsDAO.countActiveRegistrations());
    }

    public List<StatsDAO.CategoryStat> categorySplit() {
        return statsDAO.categorySplit();
    }
}
