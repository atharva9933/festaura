package com.festaura.live;

import com.festaura.dao.FeedbackDAO;
import com.festaura.dao.FinanceDAO;
import com.festaura.dao.TeamDAO;
import com.festaura.dao.VolunteerDAO;
import com.festaura.service.FeedbackService;
import com.festaura.service.ScheduleService;
import com.festaura.util.DBConnection;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Teams, feedback, volunteers and finance against the real schema, on throwaway TEST_ rows. */
class LivePhase9Test {

    private static final String EVENT = "TEST_Phase9Event";
    private static final String SPONSOR = "TEST_Sponsor";
    private static final String CATEGORY = "TEST_Category";

    private static List<Integer> someUsers(int n) throws Exception {
        List<Integer> out = new ArrayList<>();
        try (var c = DBConnection.getConnection();
             var ps = c.prepareStatement("SELECT user_id FROM users ORDER BY user_id LIMIT ?")) {
            ps.setInt(1, n);
            try (var rs = ps.executeQuery()) {
                while (rs.next()) out.add(rs.getInt(1));
            }
        }
        return out;
    }

    @Test
    void teamsFeedbackAndVolunteersRoundTrip() throws Exception {
        assumeTrue(LiveDb.available(), "no database");
        int festId = LiveDb.count("SELECT MIN(fest_id) FROM fests");
        List<Integer> users = someUsers(3);
        assumeTrue(festId > 0 && users.size() == 3, "need a fest and three users");
        LiveDb.requireTestName(EVENT);
        LiveDb.exec("DELETE FROM events WHERE name = ?", EVENT);
        int eventId = LiveDb.insert("INSERT INTO events (fest_id, name, status, max_participants, team_type, min_team_size, max_team_size) " +
                "VALUES (?, ?, 'ONGOING', 10, 'DUO', 2, 2)", festId, EVENT);
        Integer dutyId = null;
        boolean hadVolunteerRow = LiveDb.count("SELECT COUNT(*) FROM volunteers WHERE user_id = ?", users.get(2)) > 0;
        try {
            for (int u : users) LiveDb.exec("INSERT INTO event_registrations (event_id, user_id) VALUES (?, ?)", eventId, u);
            int u1 = users.get(0), u2 = users.get(1), u3 = users.get(2);

            // ---- teams ----
            TeamDAO teams = new TeamDAO();
            assertTrue(teams.teamEventsFor(u1).stream().anyMatch(e -> e.eventId() == eventId));
            assertEquals(3, teams.lookingForTeam(eventId).size());
            int teamId = teams.createTeam(eventId, "TEST_Team", u1);
            assertEquals(teamId, teams.teamIdOf(eventId, u1));
            assertEquals(teamId, LiveDb.count("SELECT team_id FROM event_registrations WHERE event_id = ? AND user_id = ?", eventId, u1));
            assertEquals(2, teams.lookingForTeam(eventId).size());

            teams.insertRequest(teamId, u2);
            teams.insertRequest(teamId, u3);
            assertTrue(teams.hasPendingRequest(teamId, u2));
            List<TeamDAO.RequestRow> pending = teams.pendingForCaptain(u1);
            assertTrue(pending.stream().anyMatch(r -> r.teamId() == teamId));
            int req2 = pending.stream().filter(r -> r.teamId() == teamId && r.requester() != null).findFirst().orElseThrow().requestId();
            int reqForU2 = LiveDb.count("SELECT request_id FROM team_requests WHERE team_id = ? AND requesting_user_id = ?", teamId, u2);
            int reqForU3 = LiveDb.count("SELECT request_id FROM team_requests WHERE team_id = ? AND requesting_user_id = ?", teamId, u3);
            assertNotNull(teams.findRequest(req2));

            assertEquals(TeamDAO.Outcome.OK, teams.accept(reqForU2));
            assertEquals(TeamDAO.Outcome.TEAM_FULL, teams.accept(reqForU3), "a DUO holds two");
            assertEquals(TeamDAO.Outcome.NOT_PENDING, teams.accept(reqForU2));
            assertEquals(2, teams.teamsForEvent(eventId).get(0).members());
            assertTrue(teams.reject(reqForU3));

            // ---- feedback ----
            FeedbackDAO feedbackDao = new FeedbackDAO();
            assertTrue(feedbackDao.canReview(eventId, u1));
            feedbackDao.insert(eventId, u1, 5, "TEST_ wonderful wonderful");
            assertFalse(feedbackDao.canReview(eventId, u1), "only one review per event");
            assertTrue(feedbackDao.ratingsPerEvent().stream().anyMatch(r -> r.eventId() == eventId && r.average() == 5.0));
            FeedbackService.Analytics analytics = new FeedbackService().analytics();
            assertTrue(analytics.totalResponses() >= 1);

            // ---- volunteers ----
            VolunteerDAO volunteers = new VolunteerDAO();
            LocalDateTime start = LocalDateTime.now().plusDays(400).withNano(0);
            final int duty = volunteers.insertDuty(u3, eventId, start, start.plusHours(2));
            dutyId = duty;
            assertTrue(volunteers.overlaps(u3, start.plusMinutes(30), start.plusHours(3)));
            assertFalse(volunteers.overlaps(u3, start.plusHours(2), start.plusHours(4)), "back-to-back shifts don't overlap");
            assertFalse(volunteers.checkOut(duty, u3, start), "can't check out before checking in");
            assertTrue(volunteers.checkIn(duty, u3, start));
            assertFalse(volunteers.checkIn(duty, u3, start), "second check-in refused");
            assertFalse(volunteers.checkIn(duty, u2, start), "someone else's duty");
            assertTrue(volunteers.checkOut(duty, u3, start.plusHours(2)));
            VolunteerDAO.Duty mine = volunteers.dutiesFor(u3).stream().filter(d -> d.dutyId() == duty).findFirst().orElseThrow();
            assertNotNull(mine.checkIn());
            assertNotNull(mine.checkOut());
            assertTrue(volunteers.allDuties().stream().anyMatch(d -> d.dutyId() == mine.dutyId()));
            assertNotNull(volunteers.volunteers());
        } finally {
            if (dutyId != null) LiveDb.exec("DELETE FROM volunteer_duties WHERE duty_id = ?", dutyId);
            if (!hadVolunteerRow) LiveDb.exec("DELETE FROM volunteers WHERE user_id = ?", users.get(2));
            LiveDb.exec("DELETE FROM events WHERE name = ?", EVENT);   // cascades registrations, teams, requests, feedback
        }
        assertEquals(0, LiveDb.count("SELECT COUNT(*) FROM teams WHERE team_name = 'TEST_Team'"));
    }

    @Test
    void financeAndScheduleQueriesRun() throws Exception {
        assumeTrue(LiveDb.available(), "no database");
        int festId = LiveDb.count("SELECT MIN(fest_id) FROM fests");
        assumeTrue(festId > 0, "no fest");
        LiveDb.exec("DELETE FROM sponsors WHERE company_name = ?", SPONSOR);
        LiveDb.exec("DELETE FROM transactions WHERE category = ? OR description = ?", CATEGORY, "Sponsor: " + SPONSOR);
        FinanceDAO dao = new FinanceDAO();
        try {
            BigDecimal incomeBefore = dao.totalsByCategory(festId, "INCOME").stream()
                    .filter(t -> t.category().equals("Sponsorship")).map(FinanceDAO.CategoryTotal::amount)
                    .findFirst().orElse(BigDecimal.ZERO);

            dao.addSponsorship(festId, SPONSOR, "Test", new BigDecimal("1234.50"), "test");
            dao.addSponsorship(festId, SPONSOR, "Test", new BigDecimal("100.00"), null);   // same sponsor reused
            assertEquals(1, LiveDb.count("SELECT COUNT(*) FROM sponsors WHERE company_name = ?", SPONSOR));
            assertTrue(dao.sponsorNames().contains(SPONSOR));
            assertEquals(new BigDecimal("1334.50"), dao.sponsorTotals(festId).stream()
                    .filter(s -> s.company().equals(SPONSOR)).findFirst().orElseThrow().amount());
            BigDecimal incomeAfter = dao.totalsByCategory(festId, "INCOME").stream()
                    .filter(t -> t.category().equals("Sponsorship")).map(FinanceDAO.CategoryTotal::amount)
                    .findFirst().orElseThrow();
            assertEquals(0, incomeAfter.subtract(incomeBefore).compareTo(new BigDecimal("1334.50")));

            dao.addExpense(festId, CATEGORY, new BigDecimal("99.99"), "test");
            assertTrue(dao.totalsByCategory(festId, "EXPENSE").stream().anyMatch(t -> t.category().equals(CATEGORY)));
            assertNotNull(dao.feesPerEvent(festId, 3));
        } finally {
            LiveDb.exec("DELETE FROM sponsors WHERE company_name = ?", SPONSOR);   // cascades sponsorship_amounts
            LiveDb.exec("DELETE FROM transactions WHERE category = ? OR description = ?", CATEGORY, "Sponsor: " + SPONSOR);
        }
        assertNull(LiveDb.string("SELECT company_name FROM sponsors WHERE company_name = ?", SPONSOR));

        // reads only: the conflict scan works on whatever the live schedule holds
        assertNotNull(new ScheduleService().allConflicts());
    }
}
