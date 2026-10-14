package com.festaura.service;

import com.festaura.dao.EntryLogDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.dao.UserDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateServiceTest {

    static class FakeUserDAO extends UserDAO {
        final List<User> users = new ArrayList<>();

        @Override
        public User findById(int userId) {
            return users.stream().filter(u -> u.getUserId() == userId).findFirst().orElse(null);
        }
    }

    static class FakeEventDAO extends EventDAO {
        Event event;

        @Override
        public Event findById(int eventId) {
            return event != null && event.getEventId() == eventId ? event : null;
        }
    }

    static class FakeRegistrationDAO extends RegistrationDAO {
        final Set<String> registered = new HashSet<>();

        @Override
        public String findStatus(int eventId, int userId) {
            return registered.contains(eventId + ":" + userId) ? Registration.REGISTERED : null;
        }
    }

    static class FakeEntryLogDAO extends EntryLogDAO {
        final Set<String> granted = new HashSet<>();
        final List<String> denied = new ArrayList<>();
        final List<String> methods = new ArrayList<>();

        @Override
        public boolean logGrantedIfFirst(int userId, int eventId, String method, Integer volunteerId) {
            methods.add("granted:" + method);
            return granted.add(eventId + ":" + userId);
        }

        @Override
        public void logDenied(int userId, int eventId, String method, Integer volunteerId, String reason) {
            methods.add("denied:" + method);
            denied.add(userId + ":" + reason);
        }
    }

    private final QrPassService qr = new QrPassService("0123456789abcdef-gate-secret".getBytes(StandardCharsets.UTF_8));
    private final FakeUserDAO users = new FakeUserDAO();
    private final FakeEventDAO events = new FakeEventDAO();
    private final FakeRegistrationDAO regs = new FakeRegistrationDAO();
    private final FakeEntryLogDAO logs = new FakeEntryLogDAO();
    private final GateService gate = new GateService(qr, users, events, regs, logs);

    private User volunteer;
    private User asha;

    private static User user(int id, Role role, String name) {
        User u = new User();
        u.setUserId(id);
        u.setRole(role);
        u.setFullName(name);
        u.setCollegeId(2);
        return u;
    }

    @BeforeEach
    void setUp() {
        volunteer = user(100, Role.VOLUNTEER, "Vik");
        asha = user(1, Role.PARTICIPANT, "Asha");
        users.users.add(asha);
        Event e = new Event();
        e.setEventId(9);
        e.setName("CodeBlitz");
        e.setStatus(EventStatus.ONGOING);
        events.event = e;
        regs.registered.add("9:1");
    }

    @Test
    void registeredParticipantIsGrantedOnce() {
        String pass = qr.payloadFor(asha);
        GateService.ScanResult first = gate.scan(volunteer, 9, pass);
        assertTrue(first.granted());
        assertEquals("Asha", first.participantName());

        GateService.ScanResult second = gate.scan(volunteer, 9, pass);
        assertFalse(second.granted());
        assertTrue(second.message().startsWith("Already checked in"));
        assertEquals(1, logs.denied.size());
    }

    @Test
    void forgedOrGarbagePassIsDeniedWithoutLogging() {
        assertFalse(gate.scan(volunteer, 9, "hello").granted());
        assertFalse(gate.scan(volunteer, 9, qr.payloadFor(asha).replace("FA1|1|", "FA1|2|")).granted());
        assertEquals(0, logs.granted.size());
        assertEquals(0, logs.denied.size());
    }

    @Test
    void unregisteredParticipantIsDeniedAndLogged() {
        regs.registered.clear();
        GateService.ScanResult r = gate.scan(volunteer, 9, qr.payloadFor(asha));
        assertFalse(r.granted());
        assertTrue(r.message().startsWith("Not registered"));
        assertEquals(1, logs.denied.size());
        assertEquals(0, logs.granted.size());
    }

    @Test
    void gateIsClosedUntilRegistrationClosesAndAfterResults() {
        for (EventStatus s : EventStatus.values()) {
            events.event.setStatus(s);
            logs.granted.clear();
            boolean expected = s == EventStatus.REG_CLOSED || s == EventStatus.ONGOING;
            assertEquals(expected, GateService.isGateOpen(s), s.name());
            assertEquals(expected, gate.scan(volunteer, 9, qr.payloadFor(asha)).granted(), s.name());
        }
    }

    @Test
    void passOfNonParticipantOrDeletedUserIsDenied() {
        User admin = user(5, Role.SUPER_ADMIN, "Root");
        users.users.add(admin);
        assertFalse(gate.scan(volunteer, 9, qr.payloadFor(admin)).granted());
        assertFalse(gate.scan(volunteer, 9, qr.payloadFor(user(77, Role.PARTICIPANT, "Ghost"))).granted());
    }

    @Test
    void onlyVolunteersAndAdminsMayScan_andEventMustExist() {
        String pass = qr.payloadFor(asha);
        assertThrows(ValidationException.class, () -> gate.scan(asha, 9, pass));
        assertThrows(ValidationException.class, () -> gate.scan(null, 9, pass));
        assertThrows(ValidationException.class, () -> gate.scan(volunteer, 404, pass));
        assertTrue(gate.scan(user(1000, Role.SUPER_ADMIN, "Root"), 9, pass).granted());
    }

    @Test
    void faceEntryUsesSameRulesAndLogsFaceMethod() {
        assertTrue(gate.admitByFace(volunteer, 9, 1).granted());
        assertEquals(List.of("granted:FACE"), logs.methods);

        GateService.ScanResult again = gate.admitByFace(volunteer, 9, 1);
        assertFalse(again.granted());
        assertTrue(again.message().startsWith("Already checked in"));
        assertEquals("denied:FACE", logs.methods.get(logs.methods.size() - 1));
    }

    @Test
    void faceEntryAlsoBlockedWhenNotRegisteredOrGateClosed() {
        regs.registered.clear();
        assertFalse(gate.admitByFace(volunteer, 9, 1).granted());
        regs.registered.add("9:1");
        events.event.setStatus(EventStatus.REG_OPEN);
        assertFalse(gate.admitByFace(volunteer, 9, 1).granted());
        assertEquals(0, logs.granted.size());
    }

    @Test
    void faceEntryRejectsStaffAndUnknownUsers() {
        assertThrows(ValidationException.class, () -> gate.admitByFace(asha, 9, 1));
        assertFalse(gate.admitByFace(volunteer, 9, 4040).granted());
        User admin = user(5, Role.SUPER_ADMIN, "Root");
        users.users.add(admin);
        assertFalse(gate.admitByFace(volunteer, 9, 5).granted());
    }
}
