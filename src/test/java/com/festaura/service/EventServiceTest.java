package com.festaura.service;

import com.festaura.dao.EventDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Role;
import com.festaura.model.TeamType;
import com.festaura.model.User;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventServiceTest {

    /** EventDAO whose status update is in memory (the constructor never touches the DB). */
    static class FakeEventDAO extends EventDAO {
        EventStatus stored;
        boolean raceLost;

        @Override
        public boolean updateStatus(int eventId, EventStatus from, EventStatus to) {
            if (raceLost || stored != from) return false;
            stored = to;
            return true;
        }
    }

    private static User user(Role role, int id) {
        User u = new User();
        u.setUserId(id);
        u.setRole(role);
        return u;
    }

    private static Event event(String name) {
        Event e = new Event();
        e.setEventId(1);
        e.setFestId(1);
        e.setName(name);
        e.setCategoryId(1);
        e.setCategoryName("Technical");
        e.setMaxParticipants(50);
        e.setTeamType(TeamType.SOLO);
        e.setMinTeamSize(1);
        e.setMaxTeamSize(1);
        e.setEntryFee(BigDecimal.ZERO);
        e.setStatus(EventStatus.DRAFT);
        e.setCreatedBy(7);
        return e;
    }

    private static Fest fest() {
        Fest f = new Fest(1, "FestAura 2026");
        f.setStartDate(LocalDate.of(2026, 9, 10));
        f.setEndDate(LocalDate.of(2026, 9, 12));
        return f;
    }

    private static final LocalDate OK_DATE = LocalDate.of(2026, 9, 11);

    // ---------- validate ----------

    @Test
    void validEventWithoutSlotPasses() {
        assertNull(EventService.validate(event("CodeBlitz"), fest(), "", null, null, null));
    }

    @Test
    void rejectsBlankNameMissingCategoryAndBadCapacity() {
        Event e = event(" ");
        assertEquals("Event name is required.", EventService.validate(e, fest(), null, null, null, null));
        e = event("X");
        e.setCategoryId(null);
        assertEquals("Choose a category.", EventService.validate(e, fest(), null, null, null, null));
        e = event("X");
        e.setMaxParticipants(0);
        assertEquals("Max participants must be greater than 0.", EventService.validate(e, fest(), null, null, null, null));
        assertEquals("Choose a fest.", EventService.validate(event("X"), null, null, null, null, null));
    }

    @Test
    void teamEventsNeedSensibleSizes() {
        Event e = event("Roborace");
        e.setTeamType(TeamType.TEAM);
        e.setMinTeamSize(1);
        e.setMaxTeamSize(4);
        assertNotNull(EventService.validate(e, fest(), null, null, null, null));
        e.setMinTeamSize(4);
        e.setMaxTeamSize(2);
        assertNotNull(EventService.validate(e, fest(), null, null, null, null));
        e.setMinTeamSize(2);
        e.setMaxTeamSize(4);
        assertNull(EventService.validate(e, fest(), null, null, null, null));
    }

    @Test
    void slotMustBeCompleteOrdered_andInsideFest() {
        Event e = event("Dance");
        LocalTime ten = LocalTime.of(10, 0), noon = LocalTime.of(12, 0);
        assertNull(EventService.validate(e, fest(), "Main Hall", OK_DATE, ten, noon));
        assertNotNull(EventService.validate(e, fest(), "Main Hall", OK_DATE, ten, null));
        assertNotNull(EventService.validate(e, fest(), "", OK_DATE, ten, noon));
        assertEquals("End time must be after start time.",
                EventService.validate(e, fest(), "Main Hall", OK_DATE, noon, ten));
        assertTrue(EventService.validate(e, fest(), "Main Hall", LocalDate.of(2026, 9, 20), ten, noon)
                .startsWith("Date must fall within the fest"));
    }

    @Test
    void negativeFeeRejected() {
        Event e = event("Quiz");
        e.setEntryFee(new BigDecimal("-1"));
        assertEquals("Entry fee can't be negative.", EventService.validate(e, fest(), null, null, null, null));
    }

    @Test
    void normalizeTeamSizeForSoloAndDuo() {
        Event e = event("Solo");
        e.setMinTeamSize(5);
        e.setMaxTeamSize(9);
        EventService.normalizeTeamSize(e);
        assertEquals(1, e.getMinTeamSize());
        assertEquals(1, e.getMaxTeamSize());
        e.setTeamType(TeamType.DUO);
        EventService.normalizeTeamSize(e);
        assertEquals(2, e.getMinTeamSize());
        assertEquals(2, e.getMaxTeamSize());
    }

    // ---------- status flow ----------

    private EventService serviceWith(FakeEventDAO dao) {
        return new EventService(dao, null, null, null);
    }

    @Test
    void advanceMovesOneStepAtATime() {
        FakeEventDAO dao = new FakeEventDAO();
        dao.stored = EventStatus.DRAFT;
        Event e = event("Hack");
        e.setSlotDate(OK_DATE);
        EventService svc = serviceWith(dao);
        User manager = user(Role.EVENT_MANAGER, 7);

        assertEquals(EventStatus.PUBLISHED, svc.advanceStatus(manager, e));
        assertEquals(EventStatus.REG_OPEN, svc.advanceStatus(manager, e));
        assertEquals(EventStatus.REG_OPEN, dao.stored);
        assertEquals(EventStatus.REG_OPEN, e.getStatus());
    }

    @Test
    void cannotPublishWithoutSchedule() {
        FakeEventDAO dao = new FakeEventDAO();
        dao.stored = EventStatus.DRAFT;
        Event e = event("Hack");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> serviceWith(dao).advanceStatus(user(Role.EVENT_MANAGER, 7), e));
        assertTrue(ex.getMessage().contains("date, time and venue"));
        assertEquals(EventStatus.DRAFT, dao.stored);
    }

    @Test
    void closedEventCannotAdvance() {
        FakeEventDAO dao = new FakeEventDAO();
        Event e = event("Done");
        e.setStatus(EventStatus.CLOSED);
        assertThrows(ValidationException.class,
                () -> serviceWith(dao).advanceStatus(user(Role.SUPER_ADMIN, 1), e));
    }

    @Test
    void staleStatusIsReportedNotOverwritten() {
        FakeEventDAO dao = new FakeEventDAO();
        dao.raceLost = true;
        Event e = event("Race");
        e.setSlotDate(OK_DATE);
        assertThrows(ValidationException.class,
                () -> serviceWith(dao).advanceStatus(user(Role.EVENT_MANAGER, 7), e));
        assertEquals(EventStatus.DRAFT, e.getStatus());
    }

    @Test
    void permissions() {
        Event e = event("Mine");
        assertTrue(EventService.canManage(user(Role.SUPER_ADMIN, 1), e));
        assertTrue(EventService.canManage(user(Role.EVENT_MANAGER, 7), e));
        assertFalse(EventService.canManage(user(Role.EVENT_MANAGER, 8), e));
        assertFalse(EventService.canManage(user(Role.PARTICIPANT, 7), e));
        assertThrows(ValidationException.class,
                () -> serviceWith(new FakeEventDAO()).advanceStatus(user(Role.PARTICIPANT, 7), e));
        assertThrows(ValidationException.class,
                () -> serviceWith(new FakeEventDAO()).advanceStatus(user(Role.EVENT_MANAGER, 8), e));
    }

    // ---------- filter ----------

    @Test
    void filterCombinesCriteria() {
        Event code = event("CodeBlitz");
        code.setStatus(EventStatus.REG_OPEN);
        Event dance = event("Dance Off");
        dance.setCategoryName("Cultural");
        dance.setTeamType(TeamType.TEAM);
        dance.setStatus(EventStatus.PUBLISHED);
        dance.setVenueName("Main Stage");
        List<Event> all = List.of(code, dance);

        assertEquals(2, EventService.filter(all, null, null, null, null).size());
        assertEquals(List.of(code), EventService.filter(all, "code", null, null, null));
        assertEquals(List.of(dance), EventService.filter(all, "STAGE", null, null, null));
        assertEquals(List.of(dance), EventService.filter(all, "", "Cultural", null, null));
        assertEquals(List.of(dance), EventService.filter(all, null, null, TeamType.TEAM, null));
        assertEquals(List.of(code), EventService.filter(all, null, null, null, EventStatus.REG_OPEN));
        assertEquals(List.of(), EventService.filter(all, "code", "Cultural", null, null));
    }

    // ---------- parsing ----------

    @Test
    void parsers() {
        assertEquals(30, EventService.parsePositiveInt(" 30 ", "Max"));
        assertThrows(ValidationException.class, () -> EventService.parsePositiveInt("abc", "Max"));
        assertThrows(ValidationException.class, () -> EventService.parsePositiveInt("0", "Max"));
        assertEquals(BigDecimal.ZERO, EventService.parseFee(""));
        assertEquals(new BigDecimal("150.50"), EventService.parseFee("150.50"));
        assertThrows(ValidationException.class, () -> EventService.parseFee("-5"));
        assertThrows(ValidationException.class, () -> EventService.parseFee("free"));
        assertNull(EventService.parseTime("", "Start"));
        assertEquals(LocalTime.of(9, 5), EventService.parseTime("9:05", "Start"));
        assertEquals(LocalTime.of(14, 30), EventService.parseTime("14:30", "Start"));
        assertThrows(ValidationException.class, () -> EventService.parseTime("25:99", "Start"));
    }
}
