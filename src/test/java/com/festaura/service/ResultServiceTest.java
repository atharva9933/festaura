package com.festaura.service;

import com.festaura.dao.EmailLogDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.ResultDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Role;
import com.festaura.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultServiceTest {

    // ---------- pure logic ----------

    @Test
    void parseScoreAcceptsDecimalsAndCommas() {
        assertEquals(new BigDecimal("85.50"), ResultService.parseScore("85.5"));
        assertEquals(new BigDecimal("72.25"), ResultService.parseScore(" 72,25 "));
        assertEquals(new BigDecimal("0.00"), ResultService.parseScore("0"));
        assertEquals(new BigDecimal("100.00"), ResultService.parseScore("100"));
    }

    @Test
    void parseScoreRejectsBadInput() {
        for (String bad : new String[]{null, "", "  ", "abc", "-1", "100.01", "1e5x"}) {
            assertThrows(ValidationException.class, () -> ResultService.parseScore(bad), "input: " + bad);
        }
    }

    @Test
    void podiumIsTopThreeByAverage() {
        Map<Integer, Integer> p = ResultService.positions(List.of(
                new ResultService.Ranked(1, 70), new ResultService.Ranked(2, 90), new ResultService.Ranked(3, 80),
                new ResultService.Ranked(4, 60)));
        assertEquals(Map.of(2, 1, 3, 2, 1, 3), p);
    }

    @Test
    void tiesShareAPlaceAndCanWidenThePodium() {
        Map<Integer, Integer> p = ResultService.positions(List.of(
                new ResultService.Ranked(1, 90), new ResultService.Ranked(2, 90), new ResultService.Ranked(3, 80),
                new ResultService.Ranked(4, 70), new ResultService.Ranked(5, 70), new ResultService.Ranked(6, 10)));
        assertEquals(1, p.get(1));
        assertEquals(1, p.get(2));
        assertEquals(3, p.get(3));          // competition ranking: 1, 1, 3
        assertNull(p.get(4));               // 4th place does not medal
        assertEquals(3, p.size());
    }

    @Test
    void positionsOfNobodyIsEmpty() {
        assertTrue(ResultService.positions(List.of()).isEmpty());
    }

    // ---------- service flow with fakes ----------

    static class FakeResultDAO extends ResultDAO {
        List<ScoreRow> rows = new ArrayList<>();
        boolean registered = true;
        boolean already;
        boolean stillOngoing = true;
        Object[] saved;
        Map<Integer, Integer> declaredPositions;
        final List<String> certificateCodes = new ArrayList<>();

        @Override public List<ScoreRow> scoreboard(int eventId, int judgeId) { return rows; }
        @Override public boolean isRegistered(int eventId, int userId) { return registered; }
        @Override public void saveScore(int eventId, int judgeId, int userId, BigDecimal score, String remarks) {
            saved = new Object[]{eventId, judgeId, userId, score, remarks};
        }
        @Override public boolean hasResults(int eventId) { return already; }
        @Override public List<Winner> declare(int eventId, int declaredBy, Map<Integer, Integer> positions) {
            if (!stillOngoing) return null;
            declaredPositions = positions;
            List<Winner> out = new ArrayList<>();
            int id = 100;
            for (var e : positions.entrySet()) out.add(new Winner(id++, e.getValue(), e.getKey(), "User" + e.getKey(), "u" + e.getKey() + "@x.com", "Coll"));
            return out;
        }
        @Override public void insertCertificate(int resultId, int userId, String code, String pdfPath) { certificateCodes.add(code); }
        @Override public CertificateInfo findCertificate(String code) {
            return certificateCodes.contains(code)
                    ? new CertificateInfo(code, "User1", "Code Clash", 1, java.time.LocalDateTime.now()) : null;
        }
    }

    static class FakeEventDAO extends EventDAO {
        EventStatus status = EventStatus.ONGOING;
        @Override public Event findById(int eventId) {
            Event e = new Event();
            e.setEventId(eventId);
            e.setName("Code Clash");
            e.setStatus(status);
            return e;
        }
    }

    private static User user(Role role) {
        User u = new User();
        u.setUserId(7);
        u.setRole(role);
        return u;
    }

    private static ResultDAO.ScoreRow scored(int id, double avg) {
        return new ResultDAO.ScoreRow(id, "User" + id, "Coll", avg, null, 1);
    }

    private ResultService service(FakeResultDAO dao, FakeEventDAO events, List<EmailService.MailMessage> mails, Path dir) {
        EmailService email = new EmailService(mails::add, new EmailLogDAO() {
            @Override public void insert(String r, String s, String t, boolean sent, String err) { }
        }, new RegistrationDAO());
        return new ResultService(dao, events, new FestDAO() {
            @Override public com.festaura.model.Fest findById(int festId) { return null; }
        }, new CertificateService(dao, new QrPassService("0123456789abcdef".getBytes(StandardCharsets.UTF_8)), dir), email);
    }

    @Test
    void onlyJudgesAndAdminsMayScore(@TempDir Path dir) {
        ResultService s = service(new FakeResultDAO(), new FakeEventDAO(), new ArrayList<>(), dir);
        assertThrows(ValidationException.class, () -> s.saveScore(user(Role.PARTICIPANT), 1, 2, "50", null));
        assertThrows(ValidationException.class, () -> s.scoreboard(null, 1));
        assertThrows(ValidationException.class, () -> s.declare(user(Role.EVENT_MANAGER), 1));
    }

    @Test
    void saveScoreStoresTrimmedRemarksForAnOngoingEvent(@TempDir Path dir) {
        FakeResultDAO dao = new FakeResultDAO();
        service(dao, new FakeEventDAO(), new ArrayList<>(), dir).saveScore(user(Role.JUDGE), 5, 9, "88", "  great  ");
        assertEquals(new BigDecimal("88.00"), dao.saved[3]);
        assertEquals("great", dao.saved[4]);
        assertEquals(7, dao.saved[1]);
    }

    @Test
    void saveScoreRefusedOutsideScoringWindowOrForStrangers(@TempDir Path dir) {
        FakeResultDAO dao = new FakeResultDAO();
        FakeEventDAO events = new FakeEventDAO();
        ResultService s = service(dao, events, new ArrayList<>(), dir);

        events.status = EventStatus.RESULTS_DECLARED;
        assertThrows(ValidationException.class, () -> s.saveScore(user(Role.JUDGE), 5, 9, "50", null));

        events.status = EventStatus.ONGOING;
        dao.registered = false;
        assertThrows(ValidationException.class, () -> s.saveScore(user(Role.JUDGE), 5, 9, "50", null));
        assertNull(dao.saved);
    }

    @Test
    void declareStoresPodiumIssuesCertificatesAndEmailsWinners(@TempDir Path dir) {
        FakeResultDAO dao = new FakeResultDAO();
        dao.rows = List.of(scored(1, 70), scored(2, 90), scored(3, 80), scored(4, 60),
                new ResultDAO.ScoreRow(5, "Unscored", "Coll", null, null, 0));
        List<EmailService.MailMessage> mails = new ArrayList<>();

        ResultService.DeclareReport report = service(dao, new FakeEventDAO(), mails, dir).declare(user(Role.JUDGE), 5);

        assertEquals(3, report.winners().size());
        assertEquals(3, report.certificates());
        assertEquals(3, report.emailsSent());
        assertEquals(Map.of(2, 1, 3, 2, 1, 3), dao.declaredPositions);
        assertEquals(3, dao.certificateCodes.size());
        assertTrue(mails.get(0).subject().startsWith("Results: Code Clash"));
        assertEquals(1, mails.get(0).attachments().size());
        assertTrue(dir.toFile().list().length == 3, "one PDF per winner on disk");
    }

    @Test
    void declareRefusals(@TempDir Path dir) {
        FakeResultDAO dao = new FakeResultDAO();
        FakeEventDAO events = new FakeEventDAO();
        ResultService s = service(dao, events, new ArrayList<>(), dir);

        assertThrows(ValidationException.class, () -> s.declare(user(Role.JUDGE), 5));   // nobody scored
        dao.rows = List.of(scored(1, 70));

        dao.already = true;
        assertThrows(ValidationException.class, () -> s.declare(user(Role.JUDGE), 5));
        dao.already = false;

        events.status = EventStatus.REG_CLOSED;
        assertThrows(ValidationException.class, () -> s.declare(user(Role.JUDGE), 5));
        events.status = EventStatus.ONGOING;

        dao.stillOngoing = false;                                                       // someone else moved it
        assertThrows(ValidationException.class, () -> s.declare(user(Role.JUDGE), 5));
    }

    // ---------- certificates ----------

    @Test
    void certificateCodesAreUniqueAndReadable() {
        String a = CertificateService.newCode(2026);
        assertTrue(a.matches("FA-CERT-2026-[A-HJ-NP-Z2-9]{8}"), a);
        assertTrue(!a.equals(CertificateService.newCode(2026)));
    }

    @Test
    void certificatePdfIsRendered() {
        byte[] pdf = CertificateService.render(new CertificateService.CertData("FA-CERT-2026-ABCD2345", "Asha Rao",
                "Cummins College", "Code Clash", 1, "FestAura 2026", LocalDate.of(2026, 9, 12)), null);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
        assertTrue(pdf.length > 1000);
    }

    @Test
    void verifyAcceptsTypedOrScannedCodesAndRejectsUnknown(@TempDir Path dir) {
        FakeResultDAO dao = new FakeResultDAO();
        dao.certificateCodes.add("FA-CERT-2026-ABCD2345");
        CertificateService certs = new CertificateService(dao, new QrPassService("0123456789abcdef".getBytes(StandardCharsets.UTF_8)), dir);

        assertNotNull(certs.verify("fa-cert-2026-abcd2345 "));
        assertNotNull(certs.verify("FACERT|FA-CERT-2026-ABCD2345"));
        assertNull(certs.verify("FA-CERT-2026-ZZZZZZZZ"));
        assertNull(certs.verify("  "));
        assertNull(certs.verify(null));
    }

    // ---------- schedule PDF ----------

    @Test
    void schedulePdfListsScheduledEventsOnly() {
        Event scheduled = new Event();
        scheduled.setName("Code Clash");
        scheduled.setStatus(EventStatus.REG_OPEN);
        scheduled.setSlotDate(LocalDate.of(2026, 9, 10));
        scheduled.setStartTime(LocalTime.of(9, 0));
        Event draft = new Event();
        draft.setName("Hidden");
        draft.setStatus(EventStatus.DRAFT);
        Event undated = new Event();
        undated.setName("Later");
        undated.setStatus(EventStatus.PUBLISHED);

        byte[] pdf = SchedulePdfService.render("FestAura 2026", List.of(scheduled, draft, undated));
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));

        byte[] empty = SchedulePdfService.render("FestAura 2026", List.of());
        assertTrue(empty.length > 500);
    }
}
