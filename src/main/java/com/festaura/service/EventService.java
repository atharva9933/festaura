package com.festaura.service;

import com.festaura.dao.CategoryDAO;
import com.festaura.dao.EventDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.VenueDAO;
import com.festaura.model.Event;
import com.festaura.model.EventCategory;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Role;
import com.festaura.model.TeamType;
import com.festaura.model.User;
import com.festaura.model.Venue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/** Event create/edit, the Feature 2 status flow, and catalog filtering. */
public class EventService {

    private final EventDAO eventDAO;
    private final VenueDAO venueDAO;
    private final FestDAO festDAO;
    private final CategoryDAO categoryDAO;

    public EventService() {
        this(new EventDAO(), new VenueDAO(), new FestDAO(), new CategoryDAO());
    }

    public EventService(EventDAO eventDAO, VenueDAO venueDAO, FestDAO festDAO, CategoryDAO categoryDAO) {
        this.eventDAO = eventDAO;
        this.venueDAO = venueDAO;
        this.festDAO = festDAO;
        this.categoryDAO = categoryDAO;
    }

    // ---------- lookups ----------

    public List<Fest> fests() {
        return festDAO.findAll();
    }

    public List<EventCategory> categories() {
        return categoryDAO.findAll();
    }

    public List<Venue> venues(int festId) {
        return venueDAO.findByFest(festId);
    }

    public Event findById(int eventId) {
        return eventDAO.findById(eventId);
    }

    /** Super Admin sees every event; an Event Manager sees the events they created. */
    public List<Event> managedEvents(User actor) {
        requireManager(actor);
        return actor.getRole() == Role.SUPER_ADMIN ? eventDAO.findAll() : eventDAO.findByCreator(actor.getUserId());
    }

    /** Events visible in the participant catalog (everything past Draft). */
    public List<Event> catalog() {
        return eventDAO.findAll().stream()
                .filter(e -> e.getStatus().isVisibleToParticipants())
                .toList();
    }

    /** Events that are running now (judges and volunteers work these). */
    public List<Event> eventsWithStatus(EventStatus... statuses) {
        List<EventStatus> wanted = List.of(statuses);
        return eventDAO.findAll().stream().filter(e -> wanted.contains(e.getStatus())).toList();
    }

    // ---------- create / edit ----------

    /**
     * Creates (eventId == 0) or updates an event, with optional schedule slot.
     * Leave venueName blank and date/start/end null for an unscheduled event.
     */
    public Event save(User actor, Event event, String venueName, LocalDate date, LocalTime start, LocalTime end) {
        requireManager(actor);
        if (event.getEventId() != 0) {
            Event existing = eventDAO.findById(event.getEventId());
            if (existing == null) throw new ValidationException("Event no longer exists.");
            if (!canManage(actor, existing)) throw new ValidationException("You can only edit your own events.");
            if (!existing.getStatus().isEditable()) {
                throw new ValidationException("Event can't be edited once it is " + existing.getStatus() + ".");
            }
            event.setStatus(existing.getStatus());
            event.setCreatedBy(existing.getCreatedBy());
        } else {
            event.setStatus(EventStatus.DRAFT);
            event.setCreatedBy(actor.getUserId());
        }
        normalizeTeamSize(event);

        Fest fest = festDAO.findById(event.getFestId());
        String error = validate(event, fest, venueName, date, start, end);
        if (error != null) throw new ValidationException(error);

        Integer venueId = null;
        if (!isBlank(venueName)) {
            venueId = venueDAO.findOrCreate(event.getFestId(), venueName.trim()).getVenueId();
        }
        return eventDAO.save(event, venueId, date, start, end);
    }

    /** Moves the event one step along the status flow and returns the new status. */
    public EventStatus advanceStatus(User actor, Event event) {
        requireManager(actor);
        if (!canManage(actor, event)) throw new ValidationException("You can only manage your own events.");
        EventStatus current = event.getStatus();
        EventStatus next = current.next();
        if (next == null) throw new ValidationException("Event is already closed.");
        if (next == EventStatus.PUBLISHED && event.getSlotDate() == null) {
            throw new ValidationException("Set a date, time and venue before publishing.");
        }
        if (!eventDAO.updateStatus(event.getEventId(), current, next)) {
            throw new ValidationException("Event status was changed by someone else. Refresh and try again.");
        }
        event.setStatus(next);
        return next;
    }

    public static boolean canManage(User actor, Event event) {
        if (actor == null || event == null) return false;
        if (actor.getRole() == Role.SUPER_ADMIN) return true;
        return actor.getRole() == Role.EVENT_MANAGER
                && event.getCreatedBy() != null && event.getCreatedBy() == actor.getUserId();
    }

    private static void requireManager(User actor) {
        if (actor == null || (actor.getRole() != Role.SUPER_ADMIN && actor.getRole() != Role.EVENT_MANAGER)) {
            throw new ValidationException("Only event managers and the Super Admin can manage events.");
        }
    }

    /** SOLO is always 1-1 and DUO always 2-2, whatever the form said. */
    static void normalizeTeamSize(Event e) {
        if (e.getTeamType() == null) e.setTeamType(TeamType.SOLO);
        switch (e.getTeamType()) {
            case SOLO -> { e.setMinTeamSize(1); e.setMaxTeamSize(1); }
            case DUO -> { e.setMinTeamSize(2); e.setMaxTeamSize(2); }
            case TEAM -> { }
        }
    }

    /** Returns a user-facing error, or null when the event can be saved. */
    public static String validate(Event e, Fest fest, String venueName,
                                  LocalDate date, LocalTime start, LocalTime end) {
        if (fest == null) return "Choose a fest.";
        if (isBlank(e.getName())) return "Event name is required.";
        if (e.getName().trim().length() > 150) return "Event name is too long.";
        if (e.getCategoryId() == null) return "Choose a category.";
        if (e.getMaxParticipants() <= 0) return "Max participants must be greater than 0.";
        if (e.getTeamType() == TeamType.TEAM) {
            if (e.getMinTeamSize() < 2) return "A team needs at least 2 members.";
            if (e.getMaxTeamSize() < e.getMinTeamSize()) return "Max team size can't be below min team size.";
        }
        if (e.getEntryFee() == null || e.getEntryFee().signum() < 0) return "Entry fee can't be negative.";

        boolean anySlot = !isBlank(venueName) || date != null || start != null || end != null;
        if (anySlot) {
            if (isBlank(venueName) || date == null || start == null || end == null) {
                return "Fill in venue, date, start and end time together (or leave all blank).";
            }
            if (!end.isAfter(start)) return "End time must be after start time.";
            if (fest.getStartDate() != null && date.isBefore(fest.getStartDate())
                    || fest.getEndDate() != null && date.isAfter(fest.getEndDate())) {
                return "Date must fall within the fest (" + fest.getStartDate() + " to " + fest.getEndDate() + ").";
            }
        }
        return null;
    }

    // ---------- catalog filter (Screen 8) ----------

    /** Any null / blank criterion matches everything. */
    public static List<Event> filter(List<Event> events, String text, String categoryName,
                                     TeamType teamType, EventStatus status) {
        String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        return events.stream()
                .filter(e -> q.isEmpty()
                        || contains(e.getName(), q) || contains(e.getDescription(), q) || contains(e.getVenueName(), q))
                .filter(e -> isBlank(categoryName) || categoryName.equals(e.getCategoryName()))
                .filter(e -> teamType == null || teamType == e.getTeamType())
                .filter(e -> status == null || status == e.getStatus())
                .toList();
    }

    // ---------- form parsing helpers ----------

    public static int parsePositiveInt(String text, String field) {
        try {
            int v = Integer.parseInt(text == null ? "" : text.trim());
            if (v <= 0) throw new ValidationException(field + " must be greater than 0.");
            return v;
        } catch (NumberFormatException ex) {
            throw new ValidationException(field + " must be a whole number.");
        }
    }

    public static BigDecimal parseFee(String text) {
        if (isBlank(text)) return BigDecimal.ZERO;
        try {
            BigDecimal fee = new BigDecimal(text.trim());
            if (fee.signum() < 0) throw new ValidationException("Entry fee can't be negative.");
            return fee;
        } catch (NumberFormatException ex) {
            throw new ValidationException("Entry fee must be a number.");
        }
    }

    /** Parses HH:mm; blank gives null. */
    public static LocalTime parseTime(String text, String field) {
        if (isBlank(text)) return null;
        try {
            return LocalTime.parse(text.trim().length() == 4 ? "0" + text.trim() : text.trim());
        } catch (DateTimeParseException ex) {
            throw new ValidationException(field + " must be in HH:mm format, e.g. 14:30.");
        }
    }

    private static boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
