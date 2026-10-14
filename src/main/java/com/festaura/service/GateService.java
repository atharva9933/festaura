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

import java.util.List;

/** Gate validation (Feature 5): signed pass + live registration check + no duplicate entry. */
public class GateService {

    public static final String METHOD_QR = "QR";
    public static final String METHOD_FACE = "FACE";

    public record ScanResult(boolean granted, String message, String participantName) {
    }

    private final QrPassService qr;
    private final UserDAO userDAO;
    private final EventDAO eventDAO;
    private final RegistrationDAO registrationDAO;
    private final EntryLogDAO entryLogDAO;

    public GateService() {
        this(new QrPassService(), new UserDAO(), new EventDAO(), new RegistrationDAO(), new EntryLogDAO());
    }

    public GateService(QrPassService qr, UserDAO userDAO, EventDAO eventDAO,
                       RegistrationDAO registrationDAO, EntryLogDAO entryLogDAO) {
        this.qr = qr;
        this.userDAO = userDAO;
        this.eventDAO = eventDAO;
        this.registrationDAO = registrationDAO;
        this.entryLogDAO = entryLogDAO;
    }

    /** Whether entry can be granted for an event in this status (registration closed, or running). */
    public static boolean isGateOpen(EventStatus status) {
        return status == EventStatus.REG_CLOSED || status == EventStatus.ONGOING;
    }

    public ScanResult scan(User volunteer, int eventId, String payload) {
        requireGateStaff(volunteer);
        QrPassService.Pass pass = qr.verify(payload);
        if (pass == null) {
            return new ScanResult(false, "Invalid pass. Not a FestAura QR code, or it was tampered with.", null);
        }
        User participant = userDAO.findById(pass.userId());
        if (participant == null || participant.getRole() != Role.PARTICIPANT) {
            return new ScanResult(false, "Pass belongs to no known participant.", null);
        }
        return admit(volunteer, eventId, participant, METHOD_QR);
    }

    /** Entry for a participant already identified by the face matcher; same rules as a QR scan. */
    public ScanResult admitByFace(User volunteer, int eventId, int participantUserId) {
        requireGateStaff(volunteer);
        User participant = userDAO.findById(participantUserId);
        if (participant == null || participant.getRole() != Role.PARTICIPANT) {
            return new ScanResult(false, "Face belongs to no known participant.", null);
        }
        return admit(volunteer, eventId, participant, METHOD_FACE);
    }

    private ScanResult admit(User volunteer, int eventId, User participant, String method) {
        Event event = eventDAO.findById(eventId);
        if (event == null) {
            throw new ValidationException("Choose the event this gate is for.");
        }
        Integer volunteerId = volunteer.getUserId();
        if (!isGateOpen(event.getStatus())) {
            return denied(participant, eventId, volunteerId, method,
                    "Entry is not open for " + event.getName() + " (" + event.getStatus().getLabel() + ").");
        }
        if (!Registration.REGISTERED.equals(registrationDAO.findStatus(eventId, participant.getUserId()))) {
            return denied(participant, eventId, volunteerId, method, "Not registered for " + event.getName() + ".");
        }
        if (!entryLogDAO.logGrantedIfFirst(participant.getUserId(), eventId, method, volunteerId)) {
            return denied(participant, eventId, volunteerId, method, "Already checked in for " + event.getName() + ".");
        }
        String name = participant.getFullName();
        return new ScanResult(true, "Welcome, " + name + "! Entry granted for " + event.getName() + ".", name);
    }

    private static void requireGateStaff(User volunteer) {
        if (volunteer == null || (volunteer.getRole() != Role.VOLUNTEER && volunteer.getRole() != Role.SUPER_ADMIN)) {
            throw new ValidationException("Only volunteers can admit participants at the gate.");
        }
    }

    public List<EntryLogDAO.Row> recent(int eventId) {
        return entryLogDAO.recentByEvent(eventId, 15);
    }

    private ScanResult denied(User participant, int eventId, Integer volunteerId, String method, String reason) {
        entryLogDAO.logDenied(participant.getUserId(), eventId, method, volunteerId, reason);
        return new ScanResult(false, reason, participant.getFullName());
    }
}
