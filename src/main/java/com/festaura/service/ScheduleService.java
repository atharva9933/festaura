package com.festaura.service;

import com.festaura.dao.EventDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.VenueDAO;
import com.festaura.model.Event;
import com.festaura.model.User;
import com.festaura.model.Venue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Feature 4: schedule changes with venue-clash detection and e-mail to the affected participants. */
public class ScheduleService {

    public enum Kind {
        VENUE_CLASH, OVER_CAPACITY
    }

    /** {@code other} is null for capacity warnings. */
    public record Conflict(Kind kind, Event event, Event other, String text) {
    }

    private final EventDAO eventDAO;
    private final VenueDAO venueDAO;
    private final EventService eventService;
    private final EmailService email;

    public ScheduleService() {
        this(new EventDAO(), new VenueDAO(), new EventService(), new EmailService());
    }

    public ScheduleService(EventDAO eventDAO, VenueDAO venueDAO, EventService eventService, EmailService email) {
        this.eventDAO = eventDAO;
        this.venueDAO = venueDAO;
        this.eventService = eventService;
        this.email = email;
    }

    /** Every scheduled event of the fest, in date and time order. */
    public List<Event> scheduled(int festId) {
        return eventDAO.findAll().stream()
                .filter(e -> e.getFestId() == festId && e.getSlotDate() != null)
                .sorted(java.util.Comparator.comparing(Event::getSlotDate)
                        .thenComparing(Event::getStartTime, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
                        .thenComparing(Event::getName))
                .toList();
    }

    public Map<String, Integer> venueCapacities(int festId) {
        Map<String, Integer> out = new HashMap<>();
        for (Venue v : venueDAO.findByFest(festId)) {
            if (v.getCapacity() != null && v.getCapacity() > 0) out.put(v.getVenueName(), v.getCapacity());
        }
        return out;
    }

    /** Conflicts of every fest that has scheduled events. */
    public List<Conflict> allConflicts() {
        List<Conflict> out = new ArrayList<>();
        eventDAO.findAll().stream().map(Event::getFestId).distinct().sorted().forEach(f -> out.addAll(conflicts(f)));
        return out;
    }

    public List<Conflict> conflicts(int festId) {
        return conflicts(scheduled(festId), venueCapacities(festId));
    }

    /** All venue clashes and over-capacity warnings among the given events. */
    public static List<Conflict> conflicts(List<Event> events, Map<String, Integer> capacityByVenue) {
        List<Conflict> out = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            Event a = events.get(i);
            if (!hasSlot(a)) continue;
            Integer cap = capacityByVenue.get(a.getVenueName());
            if (cap != null && a.getMaxParticipants() > cap) {
                out.add(new Conflict(Kind.OVER_CAPACITY, a, null, a.getName() + " allows " + a.getMaxParticipants()
                        + " participants but " + a.getVenueName() + " holds " + cap + "."));
            }
            for (int j = i + 1; j < events.size(); j++) {
                Event b = events.get(j);
                if (hasSlot(b) && clash(a.getVenueName(), a.getSlotDate(), a.getStartTime(), a.getEndTime(), b)) {
                    out.add(new Conflict(Kind.VENUE_CLASH, a, b, a.getName() + " and " + b.getName() + " both use "
                            + a.getVenueName() + " on " + a.getSlotDate() + " (" + a.getStartTime() + "-" + a.getEndTime()
                            + " vs " + b.getStartTime() + "-" + b.getEndTime() + ")."));
                }
            }
        }
        return out;
    }

    /** Events (other than {@code moving}) that would overlap with the proposed slot. */
    public static List<Event> clashesWith(Event moving, String venue, LocalDate date, LocalTime start, LocalTime end,
                                          List<Event> others) {
        List<Event> out = new ArrayList<>();
        for (Event o : others) {
            if (o.getEventId() != moving.getEventId() && hasSlot(o) && clash(venue, date, start, end, o)) out.add(o);
        }
        return out;
    }

    private static boolean clash(String venue, LocalDate date, LocalTime start, LocalTime end, Event other) {
        return venue != null && venue.equalsIgnoreCase(other.getVenueName())
                && Objects.equals(date, other.getSlotDate())
                && start.isBefore(other.getEndTime()) && other.getStartTime().isBefore(end);
    }

    private static boolean hasSlot(Event e) {
        return e.getVenueName() != null && e.getSlotDate() != null && e.getStartTime() != null && e.getEndTime() != null;
    }

    /**
     * Moves the event to a new slot unless it would clash with another event at the same venue.
     * Registered participants are emailed when the event already had a different slot.
     *
     * @return how many participants were emailed
     */
    public int reschedule(User actor, Event event, String venue, LocalDate date, String startText, String endText) {
        LocalTime start = EventService.parseTime(startText, "Start time");
        LocalTime end = EventService.parseTime(endText, "End time");
        if (venue == null || venue.isBlank() || date == null) {
            throw new ValidationException("Choose a venue and a date.");
        }
        if (!end.isAfter(start)) throw new ValidationException("End time must be after start time.");

        List<Event> same = clashesWith(event, venue.trim(), date, start, end, scheduled(event.getFestId()));
        if (!same.isEmpty()) {
            throw new ValidationException("Clash at " + venue.trim() + ": " + same.get(0).getName() + " runs "
                    + same.get(0).getStartTime() + "-" + same.get(0).getEndTime() + " that day.");
        }

        boolean hadSlot = hasSlot(event);
        boolean changed = !hadSlot || !venue.trim().equalsIgnoreCase(event.getVenueName())
                || !date.equals(event.getSlotDate()) || !start.equals(event.getStartTime()) || !end.equals(event.getEndTime());
        Event saved = eventService.save(actor, event, venue.trim(), date, start, end);
        saved.setVenueName(venue.trim());
        saved.setSlotDate(date);
        saved.setStartTime(start);
        saved.setEndTime(end);
        return hadSlot && changed ? email.notifyScheduleChange(saved) : 0;
    }
}
