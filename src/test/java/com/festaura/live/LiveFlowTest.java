package com.festaura.live;

import com.festaura.dao.CollegeDAO;
import com.festaura.dao.EmailLogDAO;
import com.festaura.dao.EntryLogDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.FaceEncodingDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.UserDAO;
import com.festaura.model.College;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.TeamType;
import com.festaura.model.User;
import com.festaura.service.CollegeService;
import com.festaura.service.EmailService;
import com.festaura.service.EventService;
import com.festaura.service.GateService;
import com.festaura.service.QrPassService;
import com.festaura.service.RegistrationService;
import com.festaura.service.UserService;
import com.festaura.service.ValidationException;
import com.festaura.vision.FaceMatcher;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Step 3: the whole fest flow through the real services and DAOs, no UI.
 * Everything created is TEST_-named and removed afterwards; row counts of every watched table must match
 * what they were before, so existing demo data is untouched.
 */
class LiveFlowTest {

    private static final String RUN = "TEST_" + UUID.randomUUID().toString().substring(0, 6);
    private static final String PASSWORD = "password1";

    private static Map<String, Integer> before;
    private static final List<String> emails = new ArrayList<>();
    private static final List<Integer> collegeIds = new ArrayList<>();
    private static int festId;

    @BeforeAll
    static void snapshotAndCreateFest() throws Exception {
        assumeTrue(LiveDb.available(), "festaura_db is not reachable; live tests skipped");
        before = LiveDb.snapshot();
        festId = LiveDb.insert("INSERT INTO fests (fest_name, theme, start_date, end_date, status) VALUES (?, ?, ?, ?, 'DRAFT')",
                RUN + "_Fest", "TEST", LocalDate.of(2030, 1, 10), LocalDate.of(2030, 1, 12));
    }

    @AfterAll
    static void cleanUp() throws Exception {
        if (before == null) return; // skipped
        // fest first: its events reference the users that created them (no cascade there)
        LiveDb.exec("DELETE FROM fests WHERE fest_id = ? AND fest_name = ?", festId, LiveDb.requireTestName(RUN + "_Fest")); // cascades events, venues, schedules, slots
        for (String email : emails) {
            LiveDb.requireTestName(email);
            LiveDb.exec("DELETE FROM users WHERE email = ?", email);          // cascades registrations, entry/face rows
            LiveDb.exec("DELETE FROM email_logs WHERE recipient_email = ?", email);
        }
        for (int id : collegeIds) {
            LiveDb.exec("DELETE FROM colleges WHERE college_id = ? AND college_name LIKE 'TEST\\_%'", id);
        }
        assertEquals(before, LiveDb.snapshot(), "live test must leave every watched table exactly as it found it");
    }

    private static String email(String tag) {
        String e = RUN.toLowerCase() + "_" + tag + "@test.invalid";
        emails.add(e);
        return e;
    }

    private static float[] embedding(long seed) {
        Random r = new Random(seed);
        float[] v = new float[FaceMatcher.EMBEDDING_SIZE];
        for (int i = 0; i < v.length; i++) v[i] = (float) r.nextGaussian();
        return v;
    }

    @Test
    void wholeFestFlow() throws Exception {
        UserDAO userDAO = new UserDAO();
        UserService users = new UserService();
        EventService events = new EventService();
        RegistrationService regs = new RegistrationService();

        // ---- people and college -------------------------------------------------------------------------
        User admin = new User();
        admin.setFullName(RUN + "_Admin");
        admin.setEmail(email("admin"));
        admin.setRole(Role.SUPER_ADMIN);
        userDAO.insert(admin, PASSWORD);
        assertTrue(admin.getUserId() > 0);
        assertNotNull(userDAO.authenticate(admin.getEmail(), PASSWORD), "bcrypt login works for a new user");
        assertNull(userDAO.authenticate(admin.getEmail(), "wrong-password"));

        College college = new CollegeService().register(RUN + "_College", "Testville", "TEST Univ", "000", "3");
        collegeIds.add(college.getCollegeId());
        assertEquals(1, new CollegeDAO().findAll().stream().filter(c -> c.getCollegeId() == college.getCollegeId()).count());
        Integer cid = college.getCollegeId();

        User p1 = users.registerParticipant(RUN + "_P1", email("p1"), "9000000001", PASSWORD, PASSWORD, cid);
        User p2 = users.registerParticipant(RUN + "_P2", email("p2"), "", PASSWORD, PASSWORD, cid);
        User p3 = users.registerParticipant(RUN + "_P3", email("p3"), "", PASSWORD, PASSWORD, cid);
        User volunteer = users.createUser(admin, RUN + "_Vol", email("vol"), "", PASSWORD, Role.VOLUNTEER, null);
        User coordinator = users.createUser(admin, RUN + "_Coord", email("coord"), "", PASSWORD, Role.COORDINATOR, cid);
        assertEquals(1, LiveDb.count("SELECT COUNT(*) FROM coordinators WHERE user_id = ? AND college_id = ?",
                coordinator.getUserId(), cid), "coordinator gets a coordinators row");
        assertThrows(ValidationException.class,
                () -> users.registerParticipant("Dup", p1.getEmail().toUpperCase(), "", PASSWORD, PASSWORD, cid));
        assertEquals(3, new CollegeDAO().countParticipants(cid));
        assertEquals(3, users.participantsOfCollege(cid).size());

        // ---- event creation and status flow ---------------------------------------------------------------
        LocalDate day = LocalDate.of(2030, 1, 11);
        Event draft = new Event();
        draft.setFestId(festId);
        draft.setName(RUN + "_Event");
        draft.setCategoryId(1);
        draft.setMaxParticipants(10);
        draft.setTeamType(TeamType.SOLO);
        draft.setEntryFee(new BigDecimal("25.50"));
        Event created = events.save(admin, draft, RUN + "_Hall", day, LocalTime.of(10, 0), LocalTime.of(12, 0));
        int eventId = created.getEventId();
        Event loaded = events.findById(eventId);
        assertEquals(EventStatus.DRAFT, loaded.getStatus());
        assertEquals(RUN + "_Hall", loaded.getVenueName());
        assertEquals(day, loaded.getSlotDate());
        assertEquals(new BigDecimal("25.50"), loaded.getEntryFee());
        assertFalse(events.catalog().stream().anyMatch(e -> e.getEventId() == eventId), "drafts are hidden from the catalog");

        loaded.setDescription("edited");
        events.save(admin, loaded, RUN + "_Hall", day, LocalTime.of(11, 0), LocalTime.of(13, 0));
        assertEquals(LocalTime.of(11, 0), events.findById(eventId).getStartTime());

        Event direct = new Event(); // EventDAO.insert (the non-transactional variant)
        direct.setFestId(festId);
        direct.setName(RUN + "_Direct");
        direct.setCategoryId(2);
        direct.setMaxParticipants(5);
        direct.setTeamType(TeamType.TEAM);
        direct.setMinTeamSize(2);
        direct.setMaxTeamSize(3);
        direct.setEntryFee(BigDecimal.ZERO);
        direct.setStatus(EventStatus.DRAFT);
        new EventDAO().insert(direct);
        assertTrue(direct.getEventId() > 0);

        Event cur = events.findById(eventId);
        assertEquals(EventStatus.PUBLISHED, events.advanceStatus(admin, cur));
        assertEquals(EventStatus.PUBLISHED, events.findById(eventId).getStatus());
        assertTrue(events.catalog().stream().anyMatch(e -> e.getEventId() == eventId));
        assertEquals(EventStatus.REG_OPEN, events.advanceStatus(admin, cur));
        assertFalse(new EventDAO().updateStatus(eventId, EventStatus.DRAFT, EventStatus.PUBLISHED),
                "stale status change must not apply");

        // ---- registration ----------------------------------------------------------------------------------
        Event open = events.findById(eventId);
        regs.register(p1, open);
        regs.register(p2, open);
        assertThrows(ValidationException.class, () -> regs.register(p1, open), "double registration");
        assertEquals(2, events.findById(eventId).getRegisteredCount());
        assertTrue(regs.isRegistered(p1, eventId));
        regs.cancel(p2, open);
        assertFalse(regs.isRegistered(p2, eventId));
        regs.register(p2, open); // re-register after cancel
        regs.register(p3, open);
        assertEquals(3, regs.forEvent(eventId).size());
        assertEquals(1, regs.forParticipant(p1).size());
        assertEquals(3, regs.forCollege(cid).size());
        assertEquals(Registration.REGISTERED, new RegistrationDAO().findStatus(eventId, p1.getUserId()));

        // college limit is 3 per event: a fourth from the same college is refused
        User p4 = users.registerParticipant(RUN + "_P4", email("p4"), "", PASSWORD, PASSWORD, cid);
        assertThrows(ValidationException.class, () -> regs.register(p4, open), "college limit");

        // ---- email: real log table, fake transport (no mail is ever sent) ---------------------------------
        List<EmailService.MailMessage> outbox = new ArrayList<>();
        EmailService mail = new EmailService(outbox::add, new EmailLogDAO(), new RegistrationDAO());
        assertEquals(3, mail.notifyStatusChange(events.findById(eventId), EventStatus.REG_OPEN));
        assertTrue(mail.sendRegistrationConfirmation(p1, open));
        assertEquals(4, outbox.size());
        assertEquals(4, LiveDb.count("SELECT COUNT(*) FROM email_logs WHERE recipient_email LIKE ? AND status = 'SENT'",
                RUN.toLowerCase() + "%"));
        EmailService failing = new EmailService(m -> { throw new Exception("550 test failure"); }, new EmailLogDAO(),
                new RegistrationDAO());
        assertFalse(failing.sendEntryPass(p1, new byte[]{1}));
        assertEquals("550 test failure", LiveDb.string(
                "SELECT error_message FROM email_logs WHERE recipient_email = ? AND status = 'FAILED'", p1.getEmail()));

        // ---- QR pass and gate ------------------------------------------------------------------------------
        QrPassService qr = new QrPassService(("secret-" + RUN + "-0123456789").getBytes(StandardCharsets.UTF_8));
        GateService gate = new GateService(qr, new UserDAO(), new EventDAO(), new RegistrationDAO(), new EntryLogDAO());
        String pass = qr.payloadFor(p1);
        assertEquals(new QrPassService.Pass(p1.getUserId(), cid), qr.verify(pass));
        assertTrue(qr.png(pass, 250).length > 200);

        assertFalse(gate.scan(volunteer, eventId, pass).granted(), "gate is closed while registration is open");
        events.advanceStatus(admin, events.findById(eventId)); // REG_CLOSED
        GateService.ScanResult granted = gate.scan(volunteer, eventId, pass);
        assertTrue(granted.granted(), granted.message());
        assertFalse(gate.scan(volunteer, eventId, pass).granted(), "second scan is a duplicate");
        assertFalse(gate.scan(volunteer, eventId, qr.payloadFor(p4)).granted(), "p4 never registered");
        assertFalse(gate.scan(volunteer, eventId, pass.replace("|" + p1.getUserId() + "|", "|" + p2.getUserId() + "|")).granted(),
                "forged pass");

        // ---- face entry through the real face tables --------------------------------------------------------
        FaceEncodingDAO faces = new FaceEncodingDAO();
        faces.save(p2.getUserId(), FaceMatcher.serialize(embedding(2)), RUN + "_p2.jpg");
        faces.save(p3.getUserId(), FaceMatcher.serialize(embedding(3)), RUN + "_p3.jpg");
        List<FaceMatcher.Enrolled> gallery = faces.findByEvent(eventId);
        assertEquals(2, gallery.size());
        FaceMatcher.Match match = FaceMatcher.best(embedding(2), gallery);
        assertTrue(match.accepted());
        assertEquals(p2.getUserId(), match.who().userId());
        assertTrue(gate.admitByFace(volunteer, eventId, match.who().userId()).granted());
        assertFalse(gate.admitByFace(volunteer, eventId, p2.getUserId()).granted(), "duplicate by face");

        // ---- the entry log tells the whole story -------------------------------------------------------------
        assertEquals(2, LiveDb.count("SELECT COUNT(*) FROM entry_logs WHERE event_id = ? AND result = 'GRANTED'", eventId));
        assertEquals(1, LiveDb.count("SELECT COUNT(*) FROM entry_logs WHERE event_id = ? AND entry_method = 'FACE' AND result = 'GRANTED'", eventId));
        assertEquals(1, LiveDb.count("SELECT COUNT(*) FROM entry_logs WHERE event_id = ? AND user_id = ? AND result = 'GRANTED' AND entry_method = 'QR'",
                eventId, p1.getUserId()));
        assertTrue(LiveDb.count("SELECT COUNT(*) FROM entry_logs WHERE event_id = ? AND result = 'DENIED' AND reason IS NOT NULL", eventId) >= 3);
        assertEquals(volunteer.getUserId(), Integer.parseInt(LiveDb.string(
                "SELECT volunteer_id FROM entry_logs WHERE event_id = ? AND user_id = ? AND result = 'GRANTED'", eventId, p1.getUserId())));
        assertTrue(gate.recent(eventId).size() >= 5);

        // ---- later statuses and cleanup of event-level data ---------------------------------------------------
        events.advanceStatus(admin, events.findById(eventId)); // ONGOING
        events.advanceStatus(admin, events.findById(eventId)); // RESULTS_DECLARED
        events.advanceStatus(admin, events.findById(eventId)); // CLOSED
        assertEquals(EventStatus.CLOSED, events.findById(eventId).getStatus());
        assertThrows(ValidationException.class, () -> events.advanceStatus(admin, events.findById(eventId)));
        assertThrows(ValidationException.class,
                () -> events.save(admin, events.findById(eventId), null, null, null, null), "closed events are read-only");

        Fest fest = events.fests().stream().filter(f -> f.getFestId() == festId).findFirst().orElseThrow();
        assertEquals(RUN + "_Fest", fest.getFestName());
        assertEquals(1, events.venues(festId).size());
        assertEquals(RUN + "_Hall", events.venues(festId).get(0).getVenueName());
    }
}
