package com.festaura.service;

import com.festaura.dao.CollegeDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.UserDAO;
import com.festaura.model.College;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.util.PasswordUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserAndRegistrationServiceTest {

    // ---------- account validation ----------

    @Test
    void accountValidation() {
        assertNull(UserService.validateAccount("Asha", "asha@x.com", "98765 43210", "password1", "password1", Role.PARTICIPANT, 1));
        assertEquals("Full name is required.",
                UserService.validateAccount(" ", "a@x.com", "", "password1", "password1", Role.PARTICIPANT, 1));
        assertEquals("Enter a valid email address.",
                UserService.validateAccount("A", "not-an-email", "", "password1", "password1", Role.PARTICIPANT, 1));
        assertEquals("Enter a valid phone number.",
                UserService.validateAccount("A", "a@x.com", "abc", "password1", "password1", Role.PARTICIPANT, 1));
        assertTrue(UserService.validateAccount("A", "a@x.com", "", "short", "short", Role.PARTICIPANT, 1)
                .startsWith("Password must be at least"));
        assertEquals("Passwords do not match.",
                UserService.validateAccount("A", "a@x.com", "", "password1", "password2", Role.PARTICIPANT, 1));
        assertEquals("Choose a college.",
                UserService.validateAccount("A", "a@x.com", "", "password1", "password1", Role.PARTICIPANT, null));
        assertEquals("Choose a college.",
                UserService.validateAccount("A", "a@x.com", "", "password1", "password1", Role.COORDINATOR, null));
        assertNull(UserService.validateAccount("A", "a@x.com", "", "password1", "password1", Role.JUDGE, null));
    }

    @Test
    void onlySuperAdminCreatesStaffAccounts() {
        User participant = new User();
        participant.setRole(Role.PARTICIPANT);
        ValidationException ex = assertThrows(ValidationException.class, () ->
                new UserService(new UserDAO()).createUser(participant, "J", "j@x.com", "", "password1", Role.JUDGE, null));
        assertTrue(ex.getMessage().contains("Super Admin"));
    }

    @Test
    void loginRequiresBothFields() {
        UserService svc = new UserService(new UserDAO());
        assertThrows(ValidationException.class, () -> svc.login("", "pw"));
        assertThrows(ValidationException.class, () -> svc.login("a@x.com", null));
    }

    // ---------- passwords ----------

    @Test
    void passwordHashRoundTripAndPrefix() {
        String hash = PasswordUtil.hash("Admin@123");
        assertTrue(hash.startsWith("$2a$"));
        assertTrue(PasswordUtil.verify("Admin@123", hash));
        assertFalse(PasswordUtil.verify("wrong", hash));
    }

    @Test
    void verifyNeverThrowsOnBadInput() {
        assertFalse(PasswordUtil.verify(null, "$2a$10$abc"));
        assertFalse(PasswordUtil.verify("x", null));
        assertFalse(PasswordUtil.verify("x", "plaintext"));
        assertFalse(PasswordUtil.verify("x", "$2b$10$KIsTSsSLTy1sp/7Axat4qODqJLr7Jdtr4qRJc0c2r6XwO3cxCpC72"));
        assertFalse(PasswordUtil.verify("x", "$2a$10$tooShort"));
        assertThrows(IllegalArgumentException.class, () -> PasswordUtil.hash(null));
    }

    @Test
    void seededAdminHashStillVerifies() {
        assertTrue(PasswordUtil.verify("Admin@123", "$2a$10$KIsTSsSLTy1sp/7Axat4qODqJLr7Jdtr4qRJc0c2r6XwO3cxCpC72"));
    }

    // ---------- college service ----------

    @Test
    void collegeLimitParsing() {
        assertEquals(0, CollegeService.parseLimit(null));
        assertEquals(0, CollegeService.parseLimit("  "));
        assertEquals(25, CollegeService.parseLimit(" 25 "));
        assertThrows(ValidationException.class, () -> CollegeService.parseLimit("-1"));
        assertThrows(ValidationException.class, () -> CollegeService.parseLimit("ten"));
    }

    @Test
    void collegeNameRequired() {
        CollegeService svc = new CollegeService(new CollegeDAO());
        assertThrows(ValidationException.class, () -> svc.register("  ", "Pune", "SPPU", "x", "10"));
        assertThrows(ValidationException.class, () -> svc.register("PICT", "Pune", "SPPU", "x", "abc"));
    }

    // ---------- registration rules (checked before any DB access) ----------

    /** RegistrationDAO / CollegeDAO that record calls and return canned values. */
    static class FakeRegistrationDAO extends RegistrationDAO {
        Outcome outcome = Outcome.REGISTERED;
        int calls;
        int limitSeen = -1;

        @Override
        public Outcome register(int eventId, int userId, Integer collegeId, int maxPerCollege) {
            calls++;
            limitSeen = maxPerCollege;
            return outcome;
        }

        @Override
        public boolean cancel(int eventId, int userId) {
            return userId == 1;
        }
    }

    static class FakeCollegeDAO extends CollegeDAO {
        @Override
        public College findById(int collegeId) {
            College c = new College("PICT", "Pune", "SPPU", "x", 15);
            c.setCollegeId(collegeId);
            return c;
        }
    }

    private static User participant(int id) {
        User u = new User();
        u.setUserId(id);
        u.setRole(Role.PARTICIPANT);
        u.setCollegeId(3);
        return u;
    }

    private static Event openEvent() {
        Event e = new Event();
        e.setEventId(9);
        e.setStatus(EventStatus.REG_OPEN);
        return e;
    }

    @Test
    void registerPassesCollegeLimitToDao() {
        FakeRegistrationDAO dao = new FakeRegistrationDAO();
        new RegistrationService(dao, new FakeCollegeDAO()).register(participant(1), openEvent());
        assertEquals(1, dao.calls);
        assertEquals(15, dao.limitSeen);
    }

    @Test
    void registerRejectedWhenNotOpenOrWrongRole_withoutTouchingDao() {
        FakeRegistrationDAO dao = new FakeRegistrationDAO();
        RegistrationService svc = new RegistrationService(dao, new FakeCollegeDAO());
        Event closed = openEvent();
        closed.setStatus(EventStatus.REG_CLOSED);
        assertThrows(ValidationException.class, () -> svc.register(participant(1), closed));
        User admin = participant(2);
        admin.setRole(Role.SUPER_ADMIN);
        assertThrows(ValidationException.class, () -> svc.register(admin, openEvent()));
        assertThrows(ValidationException.class, () -> svc.register(null, openEvent()));
        assertEquals(0, dao.calls);
    }

    @Test
    void daoOutcomesBecomeUserMessages() {
        FakeRegistrationDAO dao = new FakeRegistrationDAO();
        RegistrationService svc = new RegistrationService(dao, new FakeCollegeDAO());
        for (RegistrationDAO.Outcome o : RegistrationDAO.Outcome.values()) {
            assertNotNull(RegistrationService.messageFor(o));
            if (o == RegistrationDAO.Outcome.REGISTERED) continue;
            dao.outcome = o;
            ValidationException ex = assertThrows(ValidationException.class,
                    () -> svc.register(participant(1), openEvent()));
            assertEquals(RegistrationService.messageFor(o), ex.getMessage());
        }
    }

    @Test
    void cancelOnlyWhileOpenAndOnlyIfRegistered() {
        RegistrationService svc = new RegistrationService(new FakeRegistrationDAO(), new FakeCollegeDAO());
        svc.cancel(participant(1), openEvent());
        assertThrows(ValidationException.class, () -> svc.cancel(participant(2), openEvent()));
        Event started = openEvent();
        started.setStatus(EventStatus.ONGOING);
        assertThrows(ValidationException.class, () -> svc.cancel(participant(1), started));
    }
}
