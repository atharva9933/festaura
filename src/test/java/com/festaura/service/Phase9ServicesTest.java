package com.festaura.service;

import com.festaura.dao.EmailLogDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.FeedbackDAO;
import com.festaura.dao.FinanceDAO;
import com.festaura.dao.PulseDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.TeamDAO;
import com.festaura.dao.UserDAO;
import com.festaura.dao.VenueDAO;
import com.festaura.dao.VolunteerDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.util.PasswordUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Team formation, schedule conflicts, volunteers, feedback, finance and settings. */
class Phase9ServicesTest {

    private static User user(int id, Role role) {
        User u = new User();
        u.setUserId(id);
        u.setRole(role);
        u.setFullName("User" + id);
        u.setEmail("u" + id + "@x.com");
        return u;
    }

    private static EmailService mailer(List<EmailService.MailMessage> sink) {
        return new EmailService(sink::add, new EmailLogDAO() {
            @Override public void insert(String r, String s, String t, boolean sent, String err) { }
        }, new RegistrationDAO() {
            @Override public List<Registration> findActiveByEvent(int eventId) {
                Registration r = new Registration();
                r.setParticipantName("Pat");
                r.setParticipantEmail("pat@x.com");
                return List.of(r);
            }
        });
    }

    // ---------- teams ----------

    static class FakeTeamDAO extends TeamDAO {
        Integer teamOfUser;
        List<TeamRow> teams = new ArrayList<>();
        boolean pending;
        RequestInfo request;
        Outcome acceptOutcome = Outcome.OK;
        boolean created, requested, rejected;

        @Override public Integer teamIdOf(int eventId, int userId) { return teamOfUser; }
        @Override public List<TeamRow> teamsForEvent(int eventId) { return teams; }
        @Override public int createTeam(int eventId, String name, int creatorId) { created = true; return 1; }
        @Override public boolean hasPendingRequest(int teamId, int userId) { return pending; }
        @Override public void insertRequest(int teamId, int userId) { requested = true; }
        @Override public RequestInfo findRequest(int requestId) { return request; }
        @Override public Outcome accept(int requestId) { return acceptOutcome; }
        @Override public boolean reject(int requestId) { rejected = true; return true; }
    }

    static class FakeUserDAO extends UserDAO {
        User stored;
        String newHash;
        @Override public User findById(int userId) { return stored; }
        @Override public void updatePassword(int userId, String hash) { newHash = hash; }
    }

    private static final TeamDAO.TeamEvent ROBO = new TeamDAO.TeamEvent(5, "Robo Race", 2, 4);

    @Test
    void createTeamValidatesNameAndMembership() {
        FakeTeamDAO dao = new FakeTeamDAO();
        TeamService s = new TeamService(dao, new FakeUserDAO(), mailer(new ArrayList<>()));
        User me = user(1, Role.PARTICIPANT);

        assertThrows(ValidationException.class, () -> s.createTeam(me, ROBO, "  "));
        assertThrows(ValidationException.class, () -> s.createTeam(me, ROBO, "x".repeat(151)));
        dao.teams = List.of(new TeamDAO.TeamRow(9, "Bolts", "Cap", 2, 1));
        assertThrows(ValidationException.class, () -> s.createTeam(me, ROBO, "bolts"));
        dao.teams = List.of();
        dao.teamOfUser = 9;
        assertThrows(ValidationException.class, () -> s.createTeam(me, ROBO, "Gears"));
        assertFalse(dao.created);

        dao.teamOfUser = null;
        s.createTeam(me, ROBO, " Gears ");
        assertTrue(dao.created);
    }

    @Test
    void joinRequestRulesAndCaptainEmail() {
        FakeTeamDAO dao = new FakeTeamDAO();
        FakeUserDAO users = new FakeUserDAO();
        users.stored = user(2, Role.PARTICIPANT);
        List<EmailService.MailMessage> mails = new ArrayList<>();
        TeamService s = new TeamService(dao, users, mailer(mails));
        User me = user(1, Role.PARTICIPANT);
        TeamDAO.TeamRow open = new TeamDAO.TeamRow(9, "Bolts", "User2", 2, 2);

        assertThrows(ValidationException.class, () -> s.requestToJoin(me, ROBO, new TeamDAO.TeamRow(9, "Bolts", "User2", 2, 4)));   // full
        assertThrows(ValidationException.class, () -> s.requestToJoin(user(2, Role.PARTICIPANT), ROBO, open));                       // own team
        dao.pending = true;
        assertThrows(ValidationException.class, () -> s.requestToJoin(me, ROBO, open));                                              // duplicate
        dao.pending = false;
        dao.teamOfUser = 3;
        assertThrows(ValidationException.class, () -> s.requestToJoin(me, ROBO, open));                                              // already in a team
        dao.teamOfUser = null;

        s.requestToJoin(me, ROBO, open);
        assertTrue(dao.requested);
        assertEquals("Team request for Robo Race", mails.get(0).subject());
        assertEquals("u2@x.com", mails.get(0).to());
    }

    @Test
    void onlyTheCaptainAnswersAndOutcomesBecomeMessages() {
        FakeTeamDAO dao = new FakeTeamDAO();
        TeamService s = new TeamService(dao, new FakeUserDAO(), mailer(new ArrayList<>()));
        User captain = user(2, Role.PARTICIPANT);
        dao.request = new TeamDAO.RequestInfo(7, 9, 5, 1, 2, "PENDING", "Bolts", "Robo Race", 4);

        assertThrows(ValidationException.class, () -> s.respond(user(3, Role.PARTICIPANT), 7, true));
        assertEquals("Added to Bolts.", s.respond(captain, 7, true));
        assertEquals("Request declined.", s.respond(captain, 7, false));
        assertTrue(dao.rejected);

        dao.acceptOutcome = TeamDAO.Outcome.TEAM_FULL;
        assertThrows(ValidationException.class, () -> s.respond(captain, 7, true));
        dao.acceptOutcome = TeamDAO.Outcome.ALREADY_IN_TEAM;
        assertThrows(ValidationException.class, () -> s.respond(captain, 7, true));
        dao.request = null;
        assertThrows(ValidationException.class, () -> s.respond(captain, 7, true));
    }

    // ---------- schedule conflicts ----------

    private static Event slot(int id, String name, String venue, int day, int startHour, int endHour, int max) {
        Event e = new Event();
        e.setEventId(id);
        e.setFestId(1);
        e.setName(name);
        e.setVenueName(venue);
        e.setSlotDate(LocalDate.of(2026, 9, day));
        e.setStartTime(LocalTime.of(startHour, 0));
        e.setEndTime(LocalTime.of(endHour, 0));
        e.setMaxParticipants(max);
        e.setStatus(EventStatus.REG_OPEN);
        return e;
    }

    @Test
    void overlappingSlotsAtTheSameVenueClash() {
        var conflicts = ScheduleService.conflicts(List.of(
                slot(1, "A", "Hall", 10, 9, 11, 50), slot(2, "B", "Hall", 10, 10, 12, 50),
                slot(3, "C", "Hall", 10, 11, 12, 50),          // starts exactly when A ends: fine
                slot(4, "D", "Lab", 10, 9, 11, 50),            // other venue: fine
                slot(5, "E", "Hall", 11, 9, 11, 50)),          // other day: fine
                Map.of());
        assertEquals(2, conflicts.size());                      // A-B and B-C
        assertTrue(conflicts.stream().allMatch(c -> c.kind() == ScheduleService.Kind.VENUE_CLASH));
    }

    @Test
    void capacityWarningWhenEventIsBiggerThanVenue() {
        var conflicts = ScheduleService.conflicts(List.of(slot(1, "Big", "Lab", 10, 9, 11, 120)), Map.of("Lab", 80));
        assertEquals(1, conflicts.size());
        assertEquals(ScheduleService.Kind.OVER_CAPACITY, conflicts.get(0).kind());
    }

    @Test
    void clashesWithIgnoresTheMovingEventItself() {
        Event moving = slot(1, "A", "Hall", 10, 9, 11, 50);
        List<Event> all = List.of(moving, slot(2, "B", "Hall", 10, 10, 12, 50));
        assertEquals(1, ScheduleService.clashesWith(moving, "hall", LocalDate.of(2026, 9, 10), LocalTime.of(9, 30), LocalTime.of(10, 30), all).size());
        assertEquals(0, ScheduleService.clashesWith(moving, "Hall", LocalDate.of(2026, 9, 10), LocalTime.of(12, 0), LocalTime.of(13, 0), all).size());
    }

    static class FakeEventDAO extends EventDAO {
        List<Event> events = new ArrayList<>();
        @Override public List<Event> findAll() { return events; }
    }

    @Test
    void rescheduleRefusesAClashBeforeSavingAnything() {
        FakeEventDAO dao = new FakeEventDAO();
        Event a = slot(1, "A", "Hall", 10, 9, 11, 50);
        dao.events = List.of(a, slot(2, "B", "Hall", 10, 11, 13, 50));
        EventService eventService = new EventService(dao, new VenueDAO(), null, null) {
            @Override public Event save(User actor, Event event, String venue, LocalDate d, LocalTime s, LocalTime e) {
                throw new AssertionError("must not save a clashing slot");
            }
        };
        ScheduleService s = new ScheduleService(dao, new VenueDAO(), eventService, mailer(new ArrayList<>()));

        ValidationException ex = assertThrows(ValidationException.class,
                () -> s.reschedule(user(9, Role.SUPER_ADMIN), a, "Hall", LocalDate.of(2026, 9, 10), "12:00", "14:00"));
        assertTrue(ex.getMessage().contains("B"));
        assertThrows(ValidationException.class, () -> s.reschedule(user(9, Role.SUPER_ADMIN), a, "Hall", LocalDate.of(2026, 9, 10), "15:00", "14:00"));
        assertThrows(ValidationException.class, () -> s.reschedule(user(9, Role.SUPER_ADMIN), a, " ", LocalDate.of(2026, 9, 10), "09:00", "10:00"));
    }

    @Test
    void rescheduleSavesAndNotifiesWhenTheSlotChanged() {
        FakeEventDAO dao = new FakeEventDAO();
        Event a = slot(1, "A", "Hall", 10, 9, 11, 50);
        dao.events = List.of(a);
        List<Event> saved = new ArrayList<>();
        EventService eventService = new EventService(dao, new VenueDAO(), null, null) {
            @Override public Event save(User actor, Event event, String venue, LocalDate d, LocalTime s, LocalTime e) {
                saved.add(event);
                return event;
            }
        };
        List<EmailService.MailMessage> mails = new ArrayList<>();
        ScheduleService s = new ScheduleService(dao, new VenueDAO(), eventService, mailer(mails));

        assertEquals(1, s.reschedule(user(9, Role.SUPER_ADMIN), a, "Hall", LocalDate.of(2026, 9, 10), "13:00", "15:00"));
        assertEquals("Schedule change: A", mails.get(0).subject());
        assertEquals(1, saved.size());

        mails.clear();
        Event same = slot(1, "A", "Hall", 10, 13, 15, 50);
        dao.events = List.of(same);
        assertEquals(0, s.reschedule(user(9, Role.SUPER_ADMIN), same, "Hall", LocalDate.of(2026, 9, 10), "13:00", "15:00"));
        assertTrue(mails.isEmpty(), "no email when nothing changed");
    }

    // ---------- volunteers ----------

    static class FakeVolunteerDAO extends VolunteerDAO {
        boolean overlap;
        boolean checkInOk = true;
        boolean checkOutOk = true;
        LocalDateTime[] inserted;
        @Override public boolean overlaps(int userId, LocalDateTime s, LocalDateTime e) { return overlap; }
        @Override public int insertDuty(int userId, int eventId, LocalDateTime s, LocalDateTime e) { inserted = new LocalDateTime[]{s, e}; return 1; }
        @Override public boolean checkIn(int dutyId, int userId, LocalDateTime when) { return checkInOk; }
        @Override public boolean checkOut(int dutyId, int userId, LocalDateTime when) { return checkOutOk; }
        @Override public boolean deleteDuty(int dutyId) { return dutyId == 1; }
    }

    private static VolunteerDAO.Duty duty(LocalDateTime start, LocalDateTime end, LocalDateTime in, LocalDateTime out) {
        return new VolunteerDAO.Duty(1, 4, "Vol", "Code Clash", "Hall", start, end, in, out);
    }

    @Test
    void dutyStateFollowsTheClock() {
        LocalDateTime start = LocalDateTime.of(2026, 9, 10, 9, 0);
        LocalDateTime end = start.plusHours(3);
        assertEquals(VolunteerService.State.UPCOMING, VolunteerService.state(duty(start, end, null, null), start.minusHours(2)));
        assertEquals(VolunteerService.State.OPEN, VolunteerService.state(duty(start, end, null, null), start.minusMinutes(20)));
        assertEquals(VolunteerService.State.OPEN, VolunteerService.state(duty(start, end, null, null), start.plusHours(1)));
        assertEquals(VolunteerService.State.MISSED, VolunteerService.state(duty(start, end, null, null), end.plusMinutes(1)));
        assertEquals(VolunteerService.State.CHECKED_IN, VolunteerService.state(duty(start, end, start, null), end.plusHours(5)));
        assertEquals(VolunteerService.State.DONE, VolunteerService.state(duty(start, end, start, end), end));
    }

    @Test
    void checkInAndOutRules() {
        FakeVolunteerDAO dao = new FakeVolunteerDAO();
        VolunteerService s = new VolunteerService(dao);
        User vol = user(4, Role.VOLUNTEER);
        LocalDateTime start = LocalDateTime.of(2026, 9, 10, 9, 0);
        LocalDateTime end = start.plusHours(3);

        assertThrows(ValidationException.class, () -> s.checkIn(vol, duty(start, end, null, null), start.minusHours(3)));   // too early
        assertThrows(ValidationException.class, () -> s.checkIn(vol, duty(start, end, null, null), end.plusHours(1)));      // missed
        assertThrows(ValidationException.class, () -> s.checkIn(vol, duty(start, end, start, null), start.plusHours(1)));   // twice
        assertThrows(ValidationException.class, () -> s.checkIn(user(5, Role.VOLUNTEER), duty(start, end, null, null), start)); // not theirs
        s.checkIn(vol, duty(start, end, null, null), start.minusMinutes(10));

        assertThrows(ValidationException.class, () -> s.checkOut(vol, duty(start, end, null, null), start.plusHours(1)));   // not checked in
        assertThrows(ValidationException.class, () -> s.checkOut(vol, duty(start, end, start, end), end));                  // twice
        s.checkOut(vol, duty(start, end, start, null), end);
    }

    @Test
    void assigningDutiesIsValidated() {
        FakeVolunteerDAO dao = new FakeVolunteerDAO();
        VolunteerService s = new VolunteerService(dao);
        User admin = user(1, Role.SUPER_ADMIN);
        VolunteerDAO.Volunteer vol = new VolunteerDAO.Volunteer(4, "Vol");
        Event ev = slot(3, "Code Clash", "Hall", 10, 9, 11, 50);
        LocalDate day = LocalDate.of(2026, 9, 10);

        assertThrows(ValidationException.class, () -> s.assign(user(2, Role.PARTICIPANT), vol, ev, day, "09:00", "12:00"));
        assertThrows(ValidationException.class, () -> s.assign(admin, null, ev, day, "09:00", "12:00"));
        assertThrows(ValidationException.class, () -> s.assign(admin, vol, null, day, "09:00", "12:00"));
        assertThrows(ValidationException.class, () -> s.assign(admin, vol, ev, null, "09:00", "12:00"));
        assertThrows(ValidationException.class, () -> s.assign(admin, vol, ev, day, "12:00", "09:00"));
        assertThrows(ValidationException.class, () -> s.assign(admin, vol, ev, day, "06:00", "20:00"));    // 14 hours
        dao.overlap = true;
        assertThrows(ValidationException.class, () -> s.assign(admin, vol, ev, day, "09:00", "12:00"));
        dao.overlap = false;
        s.assign(admin, vol, ev, day, "09:00", "12:00");
        assertEquals(day.atTime(9, 0), dao.inserted[0]);
        assertThrows(ValidationException.class, () -> s.remove(admin, 99));
        s.remove(admin, 1);
    }

    // ---------- feedback ----------

    @Test
    void keywordsIgnoreStopWordsAndShortWords() {
        var kw = FeedbackService.keywords(java.util.Arrays.asList("The sound was terrible, terrible!", "Great judges. Sound system is great", null, "an of"), 3);
        assertEquals(3, kw.size());
        assertEquals(2, kw.get(0).count());                    // great, sound and terrible all appear twice
        assertTrue(kw.stream().allMatch(k -> k.count() == 2));
        assertTrue(kw.stream().anyMatch(k -> k.word().equals("sound")));
        assertTrue(kw.stream().noneMatch(k -> k.word().equals("the") || k.word().equals("was")));
    }

    @Test
    void analyticsRankEventsAndNeedEnoughRatingsToBePraisedOrCriticised() {
        var ratings = List.of(
                new FeedbackDAO.EventRating(1, "Hackathon", 10, 4.6), new FeedbackDAO.EventRating(2, "Quiz", 5, 3.0),
                new FeedbackDAO.EventRating(3, "Dance", 8, 4.1), new FeedbackDAO.EventRating(4, "Lonely", 1, 5.0),
                new FeedbackDAO.EventRating(5, "Chess", 4, 2.2));
        FeedbackService.Analytics a = FeedbackService.analyse(ratings, List.of(new FeedbackDAO.Comment(1, 5, "brilliant brilliant")));

        assertEquals("Lonely", a.byEvent().get(0).event());                   // listed, ranked first by average
        assertEquals("Hackathon", a.mostPraised().get(0).event());            // but one rating is too few to praise
        assertTrue(a.mostPraised().stream().noneMatch(r -> r.event().equals("Lonely")));
        assertEquals("Chess", a.mostCriticised().get(0).event());
        assertEquals(28, a.totalResponses());
        assertEquals((10 * 4.6 + 5 * 3.0 + 8 * 4.1 + 5.0 + 4 * 2.2) / 28, a.overallAverage(), 1e-9);
        assertEquals("brilliant", a.keywords().get(0).word());
    }

    @Test
    void emptyAnalyticsAreSafeAndReportRenders() {
        FeedbackService.Analytics a = FeedbackService.analyse(List.of(), List.of());
        assertEquals(0, a.totalResponses());
        assertEquals(0.0, a.overallAverage());
        byte[] pdf = FeedbackService.renderReport(a);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
    }

    static class FakeFeedbackDAO extends FeedbackDAO {
        boolean reviewable = true;
        int[] inserted;
        String insertedComment;
        @Override public boolean canReview(int eventId, int userId) { return reviewable; }
        @Override public void insert(int eventId, int userId, int rating, String comment) {
            inserted = new int[]{eventId, userId, rating};
            insertedComment = comment;
        }
    }

    @Test
    void submitValidatesRatingCommentAndEligibility(@TempDir Path dir) {
        FakeFeedbackDAO dao = new FakeFeedbackDAO();
        FeedbackService s = new FeedbackService(dao, dir);
        User me = user(1, Role.PARTICIPANT);

        assertThrows(ValidationException.class, () -> s.submit(me, 5, 0, "x"));
        assertThrows(ValidationException.class, () -> s.submit(me, 5, 6, "x"));
        assertThrows(ValidationException.class, () -> s.submit(me, 5, 3, "y".repeat(1001)));
        dao.reviewable = false;
        assertThrows(ValidationException.class, () -> s.submit(me, 5, 3, "x"));
        assertNull(dao.inserted);

        dao.reviewable = true;
        s.submit(me, 5, 4, "   ");
        assertEquals(4, dao.inserted[2]);
        assertNull(dao.insertedComment, "blank comment is stored as null");
        s.submit(me, 5, 5, "  Loved it ");
        assertEquals("Loved it", dao.insertedComment);
    }

    // ---------- finance ----------

    @Test
    void amountsAreParsedStrictly() {
        assertEquals(new BigDecimal("2500.00"), FinanceService.parseAmount("2,500"));
        assertEquals(new BigDecimal("99.50"), FinanceService.parseAmount(" 99.5 "));
        for (String bad : new String[]{null, "", "abc", "0", "-5", "1000000000"}) {
            assertThrows(ValidationException.class, () -> FinanceService.parseAmount(bad), "input: " + bad);
        }
    }

    @Test
    void breakEvenMessageCoversShortfallExactAndSurplus() {
        assertEquals("Fest needs Rs 45,000.00 more to cover costs", FinanceService.breakEvenMessage(new BigDecimal("-45000")));
        assertEquals("Income exactly covers costs", FinanceService.breakEvenMessage(BigDecimal.ZERO));
        assertEquals("Costs are covered, with a surplus of Rs 1,200.50", FinanceService.breakEvenMessage(new BigDecimal("1200.5")));
    }

    static class FakeFinanceDAO extends FinanceDAO {
        String lastExpense;
        String lastSponsor;
        @Override public List<CategoryTotal> totalsByCategory(int festId, String type) {
            return type.equals("INCOME")
                    ? List.of(new CategoryTotal("Registration Fee", new BigDecimal("100000")), new CategoryTotal("Sponsorship", new BigDecimal("210000")))
                    : List.of(new CategoryTotal("Venue", new BigDecimal("45000")), new CategoryTotal("Prizes", new BigDecimal("70000")));
        }
        @Override public List<EventFees> feesPerEvent(int festId, int limit) { return List.of(); }
        @Override public List<SponsorTotal> sponsorTotals(int festId) { return List.of(); }
        @Override public void addExpense(int festId, String category, BigDecimal amount, String description) { lastExpense = category + ":" + amount; }
        @Override public void addSponsorship(int festId, String company, String tier, BigDecimal amount, String notes) { lastSponsor = company + ":" + amount; }
    }

    private static PulseDAO fest(Integer id) {
        return new PulseDAO() {
            @Override public Integer currentFestId() { return id; }
        };
    }

    @Test
    void financeSummaryTotalsAndPermissions() {
        FakeFinanceDAO dao = new FakeFinanceDAO();
        FinanceService s = new FinanceService(dao, fest(1));
        User admin = user(1, Role.SUPER_ADMIN);

        FinanceService.Summary sum = s.summary(admin);
        assertEquals(new BigDecimal("310000"), sum.totalIncome());
        assertEquals(new BigDecimal("115000"), sum.totalExpenses());
        assertEquals(new BigDecimal("195000"), sum.net());
        assertEquals(new BigDecimal("100000"), sum.feesCollected());
        assertEquals(new BigDecimal("210000"), sum.sponsorshipIncome());
        assertTrue(sum.breakEven().startsWith("Costs are covered"));

        assertThrows(ValidationException.class, () -> s.summary(user(2, Role.EVENT_MANAGER)));
        assertThrows(ValidationException.class, () -> s.addExpense(user(2, Role.PARTICIPANT), "Venue", "10", null));
        assertNull(new FinanceService(dao, fest(null)).summary(admin));
        assertThrows(ValidationException.class, () -> new FinanceService(dao, fest(null)).addExpense(admin, "Venue", "10", null));
    }

    @Test
    void financeWritesAreValidated() {
        FakeFinanceDAO dao = new FakeFinanceDAO();
        FinanceService s = new FinanceService(dao, fest(1));
        User admin = user(1, Role.SUPER_ADMIN);

        assertThrows(ValidationException.class, () -> s.addExpense(admin, " ", "10", null));
        assertThrows(ValidationException.class, () -> s.addExpense(admin, "Venue", "-3", null));
        assertThrows(ValidationException.class, () -> s.addSponsorship(admin, "", "Gold", "100", null));
        assertThrows(ValidationException.class, () -> s.addSponsorship(admin, "Acme", "Gold", "zero", null));
        s.addExpense(admin, " Venue ", "1,000", "stage");
        s.addSponsorship(admin, " Acme ", "", "5000", null);
        assertEquals("Venue:1000.00", dao.lastExpense);
        assertEquals("Acme:5000.00", dao.lastSponsor);
    }

    // ---------- settings ----------

    @Test
    void newPasswordRules() {
        assertNull(SettingsService.validateNewPassword("old", "newpass123", "newpass123"));
        assertTrue(SettingsService.validateNewPassword("old", "short", "short").contains("at least"));
        assertTrue(SettingsService.validateNewPassword("old", "newpass123", "different1").contains("match"));
        assertTrue(SettingsService.validateNewPassword("samepass1", "samepass1", "samepass1").contains("different"));
    }

    @Test
    void changePasswordChecksTheCurrentOneAndStoresABcryptHash() {
        FakeUserDAO dao = new FakeUserDAO();
        dao.stored = user(1, Role.PARTICIPANT);
        dao.stored.setPasswordHash(PasswordUtil.hash("OldPass123"));
        SettingsService s = new SettingsService(dao, mailer(new ArrayList<>()));
        User me = user(1, Role.PARTICIPANT);

        assertThrows(ValidationException.class, () -> s.changePassword(me, "WrongPass1", "NewPass123", "NewPass123"));
        assertThrows(ValidationException.class, () -> s.changePassword(me, "", "NewPass123", "NewPass123"));
        assertNull(dao.newHash);

        s.changePassword(me, "OldPass123", "NewPass123", "NewPass123");
        assertTrue(dao.newHash.startsWith("$2a$"));
        assertTrue(PasswordUtil.verify("NewPass123", dao.newHash));
        assertEquals(dao.newHash, me.getPasswordHash());
    }

    @Test
    void emailStatusNeverShowsCredentials() {
        String status = new SettingsService(new FakeUserDAO(), mailer(new ArrayList<>())).emailStatus();
        assertFalse(status.toLowerCase().contains("password"));
    }
}
