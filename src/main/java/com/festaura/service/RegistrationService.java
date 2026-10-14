package com.festaura.service;

import com.festaura.dao.CollegeDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.model.College;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.model.Role;
import com.festaura.model.User;

import java.util.List;

/** Participant registration for events (Screen 9) and registration lists for dashboards. */
public class RegistrationService {

    private final RegistrationDAO registrationDAO;
    private final CollegeDAO collegeDAO;

    public RegistrationService() {
        this(new RegistrationDAO(), new CollegeDAO());
    }

    public RegistrationService(RegistrationDAO registrationDAO, CollegeDAO collegeDAO) {
        this.registrationDAO = registrationDAO;
        this.collegeDAO = collegeDAO;
    }

    public void register(User participant, Event event) {
        if (participant == null || participant.getRole() != Role.PARTICIPANT) {
            throw new ValidationException("Only participants can register for events.");
        }
        if (event == null) throw new ValidationException("Event not found.");
        if (event.getStatus() != EventStatus.REG_OPEN) {
            throw new ValidationException("Registration is not open for this event.");
        }
        int collegeLimit = 0;
        if (participant.getCollegeId() != null) {
            College college = collegeDAO.findById(participant.getCollegeId());
            if (college != null) collegeLimit = college.getMaxParticipantsPerEvent();
        }
        RegistrationDAO.Outcome outcome = registrationDAO.register(
                event.getEventId(), participant.getUserId(), participant.getCollegeId(), collegeLimit);
        if (outcome != RegistrationDAO.Outcome.REGISTERED) {
            throw new ValidationException(messageFor(outcome));
        }
    }

    public void cancel(User participant, Event event) {
        if (participant == null || event == null) throw new ValidationException("Nothing to cancel.");
        if (event.getStatus() != EventStatus.REG_OPEN) {
            throw new ValidationException("Registrations can only be cancelled while registration is open.");
        }
        if (!registrationDAO.cancel(event.getEventId(), participant.getUserId())) {
            throw new ValidationException("You are not registered for this event.");
        }
    }

    public boolean isRegistered(User participant, int eventId) {
        return participant != null
                && Registration.REGISTERED.equals(registrationDAO.findStatus(eventId, participant.getUserId()));
    }

    public List<Registration> forParticipant(User participant) {
        return registrationDAO.findByUser(participant.getUserId());
    }

    public List<Registration> forEvent(int eventId) {
        return registrationDAO.findActiveByEvent(eventId);
    }

    public List<Registration> forCollege(int collegeId) {
        return registrationDAO.findActiveByCollege(collegeId);
    }

    public static String messageFor(RegistrationDAO.Outcome outcome) {
        return switch (outcome) {
            case REGISTERED -> "Registered.";
            case EVENT_NOT_FOUND -> "Event not found.";
            case NOT_OPEN -> "Registration is not open for this event.";
            case ALREADY_REGISTERED -> "You are already registered for this event.";
            case EVENT_FULL -> "Sorry, this event is full.";
            case COLLEGE_LIMIT_REACHED -> "Your college has reached its participant limit for this event.";
        };
    }
}
