package com.festaura.service;

import com.festaura.dao.CategoryDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.VenueDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Role;
import com.festaura.model.TeamType;
import com.festaura.model.User;
import com.festaura.model.Venue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** EventService.save / listing rules, with in-memory DAOs. */
class EventServiceSaveTest {

    record SaveCall(Event event, Integer venueId, LocalDate date, LocalTime start, LocalTime end) {
    }

    static class FakeEventDAO extends EventDAO {
        final List<SaveCall> saves = new ArrayList<>();
        final List<Event> stored = new ArrayList<>();

        @Override
        public Event save(Event event, Integer venueId, LocalDate date, LocalTime start, LocalTime end) {
            saves.add(new SaveCall(event, venueId, date, start, end));
            if (event.getEventId() == 0) event.setEventId(100 + saves.size());
            return event;
        }

        @Override
        public Event findById(int eventId) {
            return stored.stream().filter(e -> e.getEventId() == eventId).findFirst().orElse(null);
        }

        @Override
        public List<Event> findAll() {
            return stored;
        }

        @Override
        public List<Event> findByCreator(int userId) {
            return stored.stream().filter(e -> e.getCreatedBy() != null && e.getCreatedBy() == userId).toList();
        }
    }

    static class FakeVenueDAO extends VenueDAO {
        final List<String> created = new ArrayList<>();

        @Override
        public Venue findOrCreate(int festId, String venueName) {
            created.add(venueName);
            Venue v = new Venue();
            v.setVenueId(55);
            v.setVenueName(venueName);
            return v;
        }
    }

    static class FakeFestDAO extends FestDAO {
        @Override
        public Fest findById(int festId) {
            if (festId != 1) return null;
            Fest f = new Fest(1, "Fest");
            f.setStartDate(LocalDate.of(2026, 9, 10));
            f.setEndDate(LocalDate.of(2026, 9, 12));
            return f;
        }
    }

    private final FakeEventDAO eventDAO = new FakeEventDAO();
    private final FakeVenueDAO venueDAO = new FakeVenueDAO();
    private final EventService svc = new EventService(eventDAO, venueDAO, new FakeFestDAO(), new CategoryDAO());
    private static final LocalDate DAY = LocalDate.of(2026, 9, 11);

    private User manager;
    private User other;
    private User admin;

    private static User user(int id, Role role) {
        User u = new User();
        u.setUserId(id);
        u.setRole(role);
        return u;
    }

    private static Event draft(String name) {
        Event e = new Event();
        e.setFestId(1);
        e.setName(name);
        e.setCategoryId(1);
        e.setMaxParticipants(30);
        e.setTeamType(TeamType.DUO);
        e.setMinTeamSize(9);
        e.setMaxTeamSize(9);
        e.setEntryFee(BigDecimal.TEN);
        return e;
    }

    private Event stored(int id, int createdBy, EventStatus status) {
        Event e = draft("Stored " + id);
        e.setEventId(id);
        e.setCreatedBy(createdBy);
        e.setStatus(status);
        eventDAO.stored.add(e);
        return e;
    }

    @BeforeEach
    void users() {
        manager = user(7, Role.EVENT_MANAGER);
        other = user(8, Role.EVENT_MANAGER);
        admin = user(1, Role.SUPER_ADMIN);
    }

    @Test
    void newEventIsDraftOwnedByCreator_andDuoSizeNormalised() {
        Event saved = svc.save(manager, draft("Quiz"), "Hall A", DAY, LocalTime.of(10, 0), LocalTime.of(11, 0));
        assertEquals(EventStatus.DRAFT, saved.getStatus());
        assertEquals(7, saved.getCreatedBy());
        assertEquals(2, saved.getMinTeamSize());
        assertEquals(2, saved.getMaxTeamSize());
        SaveCall call = eventDAO.saves.get(0);
        assertEquals(55, call.venueId());
        assertEquals(List.of("Hall A"), venueDAO.created);
        assertEquals(DAY, call.date());
    }

    @Test
    void venueNameIsTrimmedAndBlankMeansUnscheduled() {
        svc.save(manager, draft("A"), "  Hall B  ", DAY, LocalTime.of(10, 0), LocalTime.of(11, 0));
        assertEquals(List.of("Hall B"), venueDAO.created);

        svc.save(manager, draft("B"), "   ", null, null, null);
        assertNull(eventDAO.saves.get(1).venueId());
        assertEquals(1, venueDAO.created.size(), "no venue row for an unscheduled event");
    }

    @Test
    void invalidEventNeverReachesTheDao() {
        Event bad = draft("");
        assertThrows(ValidationException.class, () -> svc.save(manager, bad, null, null, null, null));
        Event noFest = draft("X");
        noFest.setFestId(99);
        assertThrows(ValidationException.class, () -> svc.save(manager, noFest, null, null, null, null));
        assertTrue(eventDAO.saves.isEmpty());
    }

    @Test
    void nonManagersCannotSave() {
        assertThrows(ValidationException.class,
                () -> svc.save(user(3, Role.PARTICIPANT), draft("X"), null, null, null, null));
        assertThrows(ValidationException.class, () -> svc.save(null, draft("X"), null, null, null, null));
        assertTrue(eventDAO.saves.isEmpty());
    }

    @Test
    void editKeepsStatusAndOwner_andIsLimitedToOwnerOrAdmin() {
        Event existing = stored(5, 7, EventStatus.REG_OPEN);
        Event edit = draft("Renamed");
        edit.setEventId(5);

        Event saved = svc.save(manager, edit, null, null, null, null);
        assertEquals(EventStatus.REG_OPEN, saved.getStatus());
        assertEquals(7, saved.getCreatedBy());

        Event edit2 = draft("Hijack");
        edit2.setEventId(5);
        assertThrows(ValidationException.class, () -> svc.save(other, edit2, null, null, null, null));
        Event edit3 = draft("Admin edit");
        edit3.setEventId(5);
        svc.save(admin, edit3, null, null, null, null);
        assertEquals(2, eventDAO.saves.size());
        assertEquals(EventStatus.REG_OPEN, existing.getStatus());
    }

    @Test
    void startedOrFinishedEventsCannotBeEdited() {
        for (EventStatus s : new EventStatus[]{EventStatus.ONGOING, EventStatus.RESULTS_DECLARED, EventStatus.CLOSED}) {
            Event e = stored(10 + s.ordinal(), 7, s);
            Event edit = draft("Late edit");
            edit.setEventId(e.getEventId());
            assertThrows(ValidationException.class, () -> svc.save(manager, edit, null, null, null, null), s.name());
        }
        assertTrue(eventDAO.saves.isEmpty());
    }

    @Test
    void editingAMissingEventIsReported() {
        Event edit = draft("Ghost");
        edit.setEventId(404);
        assertThrows(ValidationException.class, () -> svc.save(manager, edit, null, null, null, null));
    }

    @Test
    void listingRules() {
        stored(1, 7, EventStatus.DRAFT);
        stored(2, 7, EventStatus.REG_OPEN);
        stored(3, 8, EventStatus.ONGOING);
        stored(4, 8, EventStatus.CLOSED);

        assertEquals(4, svc.managedEvents(admin).size());
        assertEquals(List.of(1, 2), svc.managedEvents(manager).stream().map(Event::getEventId).toList());
        assertThrows(ValidationException.class, () -> svc.managedEvents(user(3, Role.PARTICIPANT)));
        assertEquals(List.of(2, 3, 4), svc.catalog().stream().map(Event::getEventId).toList());
        assertEquals(List.of(3, 4), svc.eventsWithStatus(EventStatus.ONGOING, EventStatus.CLOSED)
                .stream().map(Event::getEventId).toList());
    }
}
