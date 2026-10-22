package com.festaura.service;

import com.festaura.dao.EventDAO;
import com.festaura.dao.FestDAO;
import com.festaura.dao.ResultDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Role;
import com.festaura.model.User;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Judges enter scores; declaring results ranks them, issues certificates and emails the winners. */
public class ResultService {

    public static final BigDecimal MAX_SCORE = new BigDecimal("100");
    private static final int PODIUM = 3;

    /** What declaring produced. */
    public record DeclareReport(List<ResultDAO.Winner> winners, int certificates, int emailsSent) {
    }

    private final ResultDAO resultDAO;
    private final EventDAO eventDAO;
    private final FestDAO festDAO;
    private final CertificateService certificates;
    private final EmailService email;

    public ResultService() {
        this(new ResultDAO(), new EventDAO(), new CertificateService(), new EmailService());
    }

    public ResultService(ResultDAO resultDAO, EventDAO eventDAO, CertificateService certificates, EmailService email) {
        this(resultDAO, eventDAO, new FestDAO(), certificates, email);
    }

    public ResultService(ResultDAO resultDAO, EventDAO eventDAO, FestDAO festDAO, CertificateService certificates,
                         EmailService email) {
        this.festDAO = festDAO;
        this.resultDAO = resultDAO;
        this.eventDAO = eventDAO;
        this.certificates = certificates;
        this.email = email;
    }

    public List<ResultDAO.ScoreRow> scoreboard(User actor, int eventId) {
        requireScorer(actor);
        return resultDAO.scoreboard(eventId, actor.getUserId());
    }

    /** Parses "85", "85.5" or "85,5" into a score between 0 and 100. */
    public static BigDecimal parseScore(String text) {
        if (text == null || text.isBlank()) throw new ValidationException("Enter a score between 0 and 100.");
        BigDecimal value;
        try {
            value = new BigDecimal(text.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new ValidationException("Score must be a number between 0 and 100.");
        }
        if (value.signum() < 0 || value.compareTo(MAX_SCORE) > 0) {
            throw new ValidationException("Score must be between 0 and 100.");
        }
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    public void saveScore(User judge, int eventId, int participantId, String scoreText, String remarks) {
        requireScorer(judge);
        BigDecimal score = parseScore(scoreText);
        Event event = requireEvent(eventId);
        if (event.getStatus() != EventStatus.ONGOING) {
            throw new ValidationException("Scores can only be entered while the event is Ongoing.");
        }
        if (!resultDAO.isRegistered(eventId, participantId)) {
            throw new ValidationException("That participant is not registered for this event.");
        }
        String note = remarks == null || remarks.isBlank() ? null : remarks.trim();
        resultDAO.saveScore(eventId, judge.getUserId(), participantId, score, note);
    }

    /** Participant ranked by average score. */
    public record Ranked(int userId, double average) {
    }

    /**
     * Top three places by average score. Equal averages share a place (competition ranking), so a tie for
     * third can give more than three winners. Unscored participants never place.
     */
    public static Map<Integer, Integer> positions(List<Ranked> scored) {
        List<Ranked> sorted = new ArrayList<>(scored);
        sorted.sort(Comparator.comparingDouble(Ranked::average).reversed().thenComparingInt(Ranked::userId));
        Map<Integer, Integer> out = new LinkedHashMap<>();
        int position = 0;
        for (int i = 0; i < sorted.size(); i++) {
            if (i == 0 || Math.abs(sorted.get(i).average() - sorted.get(i - 1).average()) > 1e-9) position = i + 1;
            if (position > PODIUM) break;
            out.put(sorted.get(i).userId(), position);
        }
        return out;
    }

    /** Declares the results of an Ongoing event: stores positions, issues certificates, emails winners. */
    public DeclareReport declare(User actor, int eventId) {
        requireScorer(actor);
        Event event = requireEvent(eventId);
        if (event.getStatus() != EventStatus.ONGOING) {
            throw new ValidationException("Results can only be declared for an Ongoing event.");
        }
        if (resultDAO.hasResults(eventId)) throw new ValidationException("Results were already declared for this event.");

        List<Ranked> scored = resultDAO.scoreboard(eventId, actor.getUserId()).stream()
                .filter(r -> r.average() != null).map(r -> new Ranked(r.userId(), r.average())).toList();
        Map<Integer, Integer> positions = positions(scored);
        if (positions.isEmpty()) throw new ValidationException("Enter at least one score before declaring results.");

        List<ResultDAO.Winner> winners = resultDAO.declare(eventId, actor.getUserId(), positions);
        if (winners == null) throw new ValidationException("The event is no longer Ongoing. Refresh and try again.");

        String fest = festName(event.getFestId());
        int issued = 0;
        int mailed = 0;
        for (ResultDAO.Winner w : winners) {
            try {
                CertificateService.IssuedCertificate cert = certificates.issue(w, event.getName(), fest);
                issued++;
                if (email.sendResult(w.name(), w.email(), event.getName(), w.position(), cert.code(), cert.pdf())) mailed++;
            } catch (RuntimeException e) {
                // results are already saved; a failed certificate must not undo them
            }
        }
        return new DeclareReport(winners, issued, mailed);
    }

    /** The fest's name for the certificate; the generic brand when it can't be read. */
    protected String festName(int festId) {
        try {
            Fest fest = festDAO.findById(festId);
            return fest == null || fest.getFestName() == null ? "FestAura" : fest.getFestName();
        } catch (RuntimeException e) {
            return "FestAura";
        }
    }

    private Event requireEvent(int eventId) {
        Event event = eventDAO.findById(eventId);
        if (event == null) throw new ValidationException("Event not found.");
        return event;
    }

    private static void requireScorer(User actor) {
        if (actor == null || (actor.getRole() != Role.JUDGE && actor.getRole() != Role.SUPER_ADMIN)) {
            throw new ValidationException("Only judges can enter scores and declare results.");
        }
    }
}
