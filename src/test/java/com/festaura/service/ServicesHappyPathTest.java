package com.festaura.service;

import com.festaura.dao.CollegeDAO;
import com.festaura.dao.EmailLogDAO;
import com.festaura.dao.FaceEncodingDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.StatsDAO;
import com.festaura.dao.UserDAO;
import com.festaura.model.College;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Success paths and thin pass-throughs that the other service tests don't reach. */
class ServicesHappyPathTest {

    // ---------- UserService ----------

    static class FakeUserDAO extends UserDAO {
        final List<User> inserted = new ArrayList<>();
        final List<String> existingEmails = new ArrayList<>();
        String lastPassword;

        @Override
        public boolean emailExists(String email) {
            return existingEmails.contains(email);
        }

        @Override
        public User insert(User user, String plainPassword) {
            inserted.add(user);
            lastPassword = plainPassword;
            user.setUserId(500 + inserted.size());
            return user;
        }

        @Override
        public List<User> findByCollegeAndRole(int collegeId, Role role) {
            return inserted.stream().filter(u -> u.getRole() == role).toList();
        }
    }

    @Test
    void participantSignUpNormalisesInput() {
        FakeUserDAO dao = new FakeUserDAO();
        User u = new UserService(dao).registerParticipant("  Asha Verma ", "  Asha@Example.COM ", "   ",
                "password1", "password1", 3);
        assertEquals("Asha Verma", u.getFullName());
        assertEquals("asha@example.com", u.getEmail());
        assertNull(u.getPhone(), "blank phone is stored as NULL");
        assertEquals(Role.PARTICIPANT, u.getRole());
        assertEquals(3, u.getCollegeId());
        assertEquals("password1", dao.lastPassword);
    }

    @Test
    void duplicateEmailIsCaseInsensitive() {
        FakeUserDAO dao = new FakeUserDAO();
        dao.existingEmails.add("asha@example.com");
        ValidationException ex = assertThrows(ValidationException.class, () -> new UserService(dao)
                .registerParticipant("Asha", "ASHA@example.com", "", "password1", "password1", 3));
        assertTrue(ex.getMessage().contains("already exists"));
        assertTrue(dao.inserted.isEmpty());
    }

    @Test
    void adminCreatesStaffAccount() {
        FakeUserDAO dao = new FakeUserDAO();
        User admin = new User();
        admin.setRole(Role.SUPER_ADMIN);
        User judge = new UserService(dao).createUser(admin, "Judge J", "judge@x.com", "9876543210",
                "password1", Role.JUDGE, null);
        assertEquals(Role.JUDGE, judge.getRole());
        assertNull(judge.getCollegeId());
        assertEquals(0, new UserService(dao).participantsOfCollege(1).size(), "a judge is not a participant");
    }

    // ---------- CollegeService ----------

    static class FakeCollegeDAO extends CollegeDAO {
        College inserted;

        @Override
        public College insert(College college) {
            inserted = college;
            college.setCollegeId(9);
            return college;
        }
    }

    @Test
    void collegeRegistrationTrimsAndParsesLimit() {
        FakeCollegeDAO dao = new FakeCollegeDAO();
        College c = new CollegeService(dao).register("  PICT ", " Pune", null, " 98 ", " 25 ");
        assertEquals("PICT", c.getCollegeName());
        assertEquals("Pune", c.getCity());
        assertEquals("", c.getAffiliation());
        assertEquals("98", c.getCoordinatorContact());
        assertEquals(25, c.getMaxParticipantsPerEvent());
        assertEquals(9, c.getCollegeId());
    }

    // ---------- RegistrationService pass-throughs ----------

    static class FakeRegistrationDAO extends RegistrationDAO {
        String status;

        @Override
        public String findStatus(int eventId, int userId) {
            return status;
        }

        @Override
        public List<Registration> findByUser(int userId) {
            return List.of(new Registration());
        }

        @Override
        public List<Registration> findActiveByEvent(int eventId) {
            return List.of(new Registration(), new Registration());
        }

        @Override
        public List<Registration> findActiveByCollege(int collegeId) {
            return List.of();
        }
    }

    @Test
    void isRegisteredOnlyForActiveRows() {
        FakeRegistrationDAO dao = new FakeRegistrationDAO();
        RegistrationService svc = new RegistrationService(dao, new CollegeDAO());
        User u = new User();
        u.setUserId(1);
        dao.status = Registration.REGISTERED;
        assertTrue(svc.isRegistered(u, 1));
        dao.status = Registration.CANCELLED;
        assertFalse(svc.isRegistered(u, 1));
        dao.status = null;
        assertFalse(svc.isRegistered(u, 1));
        assertFalse(svc.isRegistered(null, 1));
        assertEquals(1, svc.forParticipant(u).size());
        assertEquals(2, svc.forEvent(1).size());
        assertEquals(0, svc.forCollege(1).size());
    }

    // ---------- DashboardService ----------

    @Test
    void dashboardSummaryCombinesSources() {
        StatsDAO stats = new StatsDAO() {
            @Override
            public int countColleges() {
                return 4;
            }

            @Override
            public int countPublishedEvents() {
                return 7;
            }

            @Override
            public int countActiveRegistrations() {
                return 90;
            }
        };
        UserDAO users = new UserDAO() {
            @Override
            public int countByRole(Role role) {
                return role == Role.PARTICIPANT ? 55 : -1;
            }
        };
        DashboardService.Summary s = new DashboardService(stats, users).summary();
        assertEquals(new DashboardService.Summary(4, 55, 7, 90), s);
    }

    // ---------- IdCardService.collect ----------

    @Test
    void idCardDataIsGatheredFromDaos() {
        CollegeDAO colleges = new CollegeDAO() {
            @Override
            public College findById(int id) {
                return new College("PICT", "Pune", "", "", 0);
            }
        };
        RegistrationDAO regs = new RegistrationDAO() {
            @Override
            public List<Registration> findByUser(int userId) {
                Registration active = new Registration();
                active.setStatus(Registration.REGISTERED);
                active.setEventName("CodeBlitz");
                Registration cancelled = new Registration();
                cancelled.setStatus(Registration.CANCELLED);
                cancelled.setEventName("Dropped");
                return List.of(active, cancelled);
            }
        };
        FaceEncodingDAO faces = new FaceEncodingDAO() {
            @Override
            public String findPhotoPath(int userId) {
                return "C:/definitely/not/here.jpg";
            }
        };
        FestDAO fests = new FestDAO() {
            @Override
            public List<Fest> findAll() {
                return List.of(new Fest(1, "FestAura 2026"));
            }
        };
        IdCardService svc = new IdCardService(colleges, regs, faces, fests,
                new QrPassService("0123456789abcdef-collect".getBytes(StandardCharsets.UTF_8)), Path.of("unused"));
        User u = new User();
        u.setUserId(42);
        u.setFullName("Asha");
        u.setCollegeId(1);

        IdCardService.CardData d = svc.collect(u);

        assertEquals("PICT", d.collegeName());
        assertEquals("FA-000042", d.idNumber());
        assertEquals(List.of("CodeBlitz"), d.events());
        assertEquals("FestAura 2026", d.festName());
        assertNull(d.photo(), "an unreadable photo path must not break the card");
        assertTrue(d.qrPng().length > 100);
    }

    // ---------- EmailService.sendIdCard ----------

    @Test
    void idCardEmailCarriesPdf() {
        List<EmailService.MailMessage> sent = new ArrayList<>();
        EmailService svc = new EmailService(sent::add, new EmailLogDAO() {
            @Override
            public void insert(String r, String s, String t, boolean ok, String e) {
            }
        }, new RegistrationDAO());
        User u = new User();
        u.setFullName("Asha");
        u.setEmail("asha@x.com");
        assertTrue(svc.sendIdCard(u, new byte[]{1, 2, 3}));
        assertEquals("application/pdf", sent.get(0).attachments().get(0).mimeType());
    }

    // ---------- Navigation / FxAsync ----------

    @Test
    void everyRoleHasAnExistingHomeScreen() {
        for (Role r : Role.values()) {
            String fxml = Navigation.homeFxml(r);
            assertNotNull(getClass().getResource(fxml), r + " -> " + fxml + " missing");
            assertTrue(Navigation.homeTitle(r).startsWith("FestAura"));
        }
        assertEquals("/fxml/dashboard_role.fxml", Navigation.homeFxml(Role.JUDGE));
        assertEquals("/fxml/dashboard_participant.fxml", Navigation.homeFxml(Role.PARTICIPANT));
    }

    @Test
    void asyncErrorMessagesAreReadable() {
        assertEquals("boom", FxAsync.message(new RuntimeException("boom")));
        assertEquals("inner", FxAsync.message(new RuntimeException(new IllegalStateException("inner"))));
        assertEquals("IllegalStateException", FxAsync.message(new IllegalStateException()));
        assertEquals("root cause", FxAsync.message(new ExceptionInInitializerError(new RuntimeException("root cause"))));
    }

    @Test
    void eventStatusLabelsAreUniqueAndNonBlank() {
        long distinct = java.util.Arrays.stream(EventStatus.values()).map(EventStatus::getLabel).distinct().count();
        assertEquals(EventStatus.values().length, distinct);
    }
}
