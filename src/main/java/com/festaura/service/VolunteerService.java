package com.festaura.service;

import com.festaura.dao.VolunteerDAO;
import com.festaura.model.Event;
import com.festaura.model.Role;
import com.festaura.model.User;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** Feature 21: assign volunteer shifts; volunteers check in and out. */
public class VolunteerService {

    public enum State {
        UPCOMING, OPEN, CHECKED_IN, DONE, MISSED
    }

    /** A volunteer may check in this long before the shift starts. */
    public static final Duration EARLY_CHECK_IN = Duration.ofMinutes(30);
    public static final Duration MAX_SHIFT = Duration.ofHours(12);

    private final VolunteerDAO dao;

    public VolunteerService() {
        this(new VolunteerDAO());
    }

    public VolunteerService(VolunteerDAO dao) {
        this.dao = dao;
    }

    public List<VolunteerDAO.Volunteer> volunteers(User actor) {
        requireOrganiser(actor);
        return dao.volunteers();
    }

    public List<VolunteerDAO.Duty> allDuties(User actor) {
        requireOrganiser(actor);
        return dao.allDuties();
    }

    public List<VolunteerDAO.Duty> myDuties(User me) {
        return dao.dutiesFor(me.getUserId());
    }

    public void assign(User actor, VolunteerDAO.Volunteer volunteer, Event event, LocalDate date,
                       String startText, String endText) {
        requireOrganiser(actor);
        if (volunteer == null) throw new ValidationException("Choose a volunteer.");
        if (event == null) throw new ValidationException("Choose an event.");
        if (date == null) throw new ValidationException("Choose a date.");
        LocalTime start = EventService.parseTime(startText, "Start time");
        LocalTime end = EventService.parseTime(endText, "End time");
        LocalDateTime from = date.atTime(start);
        LocalDateTime to = date.atTime(end);
        String error = validateShift(from, to);
        if (error != null) throw new ValidationException(error);
        if (dao.overlaps(volunteer.userId(), from, to)) {
            throw new ValidationException(volunteer.name() + " already has a shift that overlaps this one.");
        }
        dao.insertDuty(volunteer.userId(), event.getEventId(), from, to);
    }

    public static String validateShift(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start)) return "Shift must end after it starts.";
        if (Duration.between(start, end).compareTo(MAX_SHIFT) > 0) return "A shift can be at most 12 hours.";
        return null;
    }

    public void remove(User actor, int dutyId) {
        requireOrganiser(actor);
        if (!dao.deleteDuty(dutyId)) throw new ValidationException("That duty no longer exists.");
    }

    public void checkIn(User me, VolunteerDAO.Duty duty, LocalDateTime now) {
        State state = state(duty, now);
        if (duty.userId() != me.getUserId()) throw new ValidationException("That is not your duty.");
        switch (state) {
            case UPCOMING -> throw new ValidationException("Check-in opens 30 minutes before the shift starts.");
            case MISSED -> throw new ValidationException("This shift is over.");
            case CHECKED_IN, DONE -> throw new ValidationException("You have already checked in.");
            default -> { }
        }
        if (!dao.checkIn(duty.dutyId(), me.getUserId(), now)) throw new ValidationException("You have already checked in.");
    }

    public void checkOut(User me, VolunteerDAO.Duty duty, LocalDateTime now) {
        if (duty.userId() != me.getUserId()) throw new ValidationException("That is not your duty.");
        State state = state(duty, now);
        if (state == State.DONE) throw new ValidationException("You have already checked out.");
        if (state != State.CHECKED_IN) throw new ValidationException("Check in first.");
        if (!dao.checkOut(duty.dutyId(), me.getUserId(), now)) throw new ValidationException("Could not check out.");
    }

    public static State state(VolunteerDAO.Duty d, LocalDateTime now) {
        if (d.checkOut() != null) return State.DONE;
        if (d.checkIn() != null) return State.CHECKED_IN;
        if (now.isAfter(d.shiftEnd())) return State.MISSED;
        if (now.isBefore(d.shiftStart().minus(EARLY_CHECK_IN))) return State.UPCOMING;
        return State.OPEN;
    }

    private static void requireOrganiser(User actor) {
        if (actor == null || (actor.getRole() != Role.SUPER_ADMIN && actor.getRole() != Role.EVENT_MANAGER)) {
            throw new ValidationException("Only organisers can assign volunteer duties.");
        }
    }
}
