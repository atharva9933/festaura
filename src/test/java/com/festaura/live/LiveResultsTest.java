package com.festaura.live;

import com.festaura.dao.ResultDAO;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Scores, the atomic declare, and certificate lookup against the real schema, on a throwaway TEST_ event. */
class LiveResultsTest {

    private static final String EVENT_NAME = "TEST_ResultsEvent";

    @Test
    void scoreDeclareAndCertificateRoundTrip() throws Exception {
        assumeTrue(LiveDb.available(), "no database");
        int judge = LiveDb.count("SELECT MIN(user_id) FROM users");
        int festId = LiveDb.count("SELECT MIN(fest_id) FROM fests");
        assumeTrue(judge > 0 && festId > 0, "no users or fests");
        List<Integer> people = new java.util.ArrayList<>();
        try (var c = com.festaura.util.DBConnection.getConnection();
             var ps = c.prepareStatement("SELECT user_id FROM users WHERE user_id <> ? ORDER BY user_id LIMIT 3")) {
            ps.setInt(1, judge);
            try (var rs = ps.executeQuery()) {
                while (rs.next()) people.add(rs.getInt(1));
            }
        }
        assumeTrue(people.size() == 3, "need three participants");

        LiveDb.requireTestName(EVENT_NAME);
        LiveDb.exec("DELETE FROM events WHERE name = ?", EVENT_NAME);
        int eventId = LiveDb.insert("INSERT INTO events (fest_id, name, status, max_participants) VALUES (?, ?, 'ONGOING', 10)",
                festId, EVENT_NAME);
        try {
            for (int p : people) LiveDb.exec("INSERT INTO event_registrations (event_id, user_id) VALUES (?, ?)", eventId, p);
            ResultDAO dao = new ResultDAO();

            assertTrue(dao.isRegistered(eventId, people.get(0)));
            assertEquals(3, dao.scoreboard(eventId, judge).size());

            dao.saveScore(eventId, judge, people.get(0), new BigDecimal("70"), null);
            dao.saveScore(eventId, judge, people.get(0), new BigDecimal("95.5"), "better on review");   // update, not a 2nd row
            dao.saveScore(eventId, judge, people.get(1), new BigDecimal("80"), null);
            assertEquals(2, LiveDb.count("SELECT COUNT(*) FROM scores WHERE event_id = ?", eventId));

            ResultDAO.ScoreRow top = dao.scoreboard(eventId, judge).get(0);
            assertEquals(people.get(0), top.userId());
            assertEquals(95.5, top.average(), 1e-9);
            assertEquals(95.5, top.myScore(), 1e-9);

            assertTrue(!dao.hasResults(eventId));
            List<ResultDAO.Winner> winners = dao.declare(eventId, judge, Map.of(people.get(0), 1, people.get(1), 2));
            assertNotNull(winners);
            assertEquals(2, winners.size());
            assertEquals(1, winners.get(0).position());
            assertTrue(dao.hasResults(eventId));
            assertEquals("RESULTS_DECLARED", LiveDb.string("SELECT status FROM events WHERE event_id = ?", eventId));

            assertNull(dao.declare(eventId, judge, Map.of(people.get(2), 1)), "second declare must be refused");
            assertEquals(2, LiveDb.count("SELECT COUNT(*) FROM results WHERE event_id = ?", eventId));

            ResultDAO.Winner first = winners.get(0);
            dao.insertCertificate(first.resultId(), first.userId(), "TEST-CERT-000001", "x.pdf");
            ResultDAO.CertificateInfo info = dao.findCertificate("TEST-CERT-000001");
            assertNotNull(info);
            assertEquals(EVENT_NAME, info.event());
            assertEquals(1, info.position());
            assertNull(dao.findCertificate("TEST-CERT-NOPE"));
        } finally {
            LiveDb.exec("DELETE FROM events WHERE name = ?", EVENT_NAME);   // cascades to registrations, scores, results, certificates
        }
        assertEquals(0, LiveDb.count("SELECT COUNT(*) FROM certificates WHERE certificate_code = 'TEST-CERT-000001'"));
    }
}
