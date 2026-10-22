package com.festaura.service;

import com.festaura.dao.TeamDAO;
import com.festaura.dao.UserDAO;
import com.festaura.model.User;

import java.util.List;

/** Feature 3: form teams across colleges and send/answer join requests. */
public class TeamService {

    private static final int MAX_NAME_LENGTH = 150;

    private final TeamDAO teamDAO;
    private final UserDAO userDAO;
    private final EmailService email;

    public TeamService() {
        this(new TeamDAO(), new UserDAO(), new EmailService());
    }

    public TeamService(TeamDAO teamDAO, UserDAO userDAO, EmailService email) {
        this.teamDAO = teamDAO;
        this.userDAO = userDAO;
        this.email = email;
    }

    public List<TeamDAO.TeamEvent> teamEvents(User me) {
        return teamDAO.teamEventsFor(me.getUserId());
    }

    public List<TeamDAO.TeamRow> teams(int eventId) {
        return teamDAO.teamsForEvent(eventId);
    }

    public List<TeamDAO.Seeker> lookingForTeam(User me, int eventId) {
        return teamDAO.lookingForTeam(eventId).stream().filter(s -> s.userId() != me.getUserId()).toList();
    }

    public List<TeamDAO.RequestRow> incomingRequests(User me) {
        return teamDAO.pendingForCaptain(me.getUserId());
    }

    public int createTeam(User me, TeamDAO.TeamEvent event, String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) throw new ValidationException("Give your team a name.");
        if (trimmed.length() > MAX_NAME_LENGTH) throw new ValidationException("Team name is too long.");
        if (teamDAO.teamIdOf(event.eventId(), me.getUserId()) != null) {
            throw new ValidationException("You are already in a team for " + event.name() + ".");
        }
        if (teamDAO.teamsForEvent(event.eventId()).stream().anyMatch(t -> t.teamName().equalsIgnoreCase(trimmed))) {
            throw new ValidationException("Another team already uses that name.");
        }
        return teamDAO.createTeam(event.eventId(), trimmed, me.getUserId());
    }

    /** Asks to join; the captain gets an email (best effort). */
    public void requestToJoin(User me, TeamDAO.TeamEvent event, TeamDAO.TeamRow team) {
        if (teamDAO.teamIdOf(event.eventId(), me.getUserId()) != null) {
            throw new ValidationException("You are already in a team for " + event.name() + ".");
        }
        if (team.members() >= event.maxTeamSize()) throw new ValidationException("That team is already full.");
        if (team.captainId() == me.getUserId()) throw new ValidationException("You created this team.");
        if (teamDAO.hasPendingRequest(team.teamId(), me.getUserId())) {
            throw new ValidationException("You already asked to join this team.");
        }
        teamDAO.insertRequest(team.teamId(), me.getUserId());
        User captain = userDAO.findById(team.captainId());
        if (captain != null) email.sendTeamRequest(captain, me.getFullName(), team.teamName(), event.name());
    }

    /** The captain answers a request; returns a short message for the screen. */
    public String respond(User me, int requestId, boolean accept) {
        TeamDAO.RequestInfo info = teamDAO.findRequest(requestId);
        if (info == null || !"PENDING".equals(info.status())) throw new ValidationException("That request is no longer pending.");
        if (info.captainId() != me.getUserId()) throw new ValidationException("Only the team captain can answer requests.");
        if (!accept) {
            teamDAO.reject(requestId);
            return "Request declined.";
        }
        TeamDAO.Outcome outcome = teamDAO.accept(requestId);
        switch (outcome) {
            case OK:
                return "Added to " + info.teamName() + ".";
            case TEAM_FULL:
                throw new ValidationException("The team is already full.");
            case ALREADY_IN_TEAM:
                throw new ValidationException("That participant already joined another team.");
            case NOT_REGISTERED:
                throw new ValidationException("That participant is no longer registered for " + info.eventName() + ".");
            default:
                throw new ValidationException("That request is no longer pending.");
        }
    }
}
