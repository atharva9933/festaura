package com.festaura.service;

import com.festaura.dao.PulseDAO;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/** FestAura Pulse: live analytics, college leaderboard and venue x time heatmap for the current fest. */
public class PulseService {

    public static final int POINTS_FIRST = 10;
    public static final int POINTS_SECOND = 6;
    public static final int POINTS_THIRD = 3;
    public static final int POINTS_ATTENDED = 1;

    public record LeaderEntry(int rank, String college, int points, int participants, int attended,
                              int firsts, int seconds, int thirds) {
    }

    /** {@code values[row][col]} = registrations for the slot at that venue and time; -1 = nothing scheduled. */
    public record Heatmap(List<String> venues, List<String> slots, int[][] values, int max) {
    }

    public record Snapshot(String festLabel, PulseDAO.LiveCounts counts, List<PulseDAO.DayCount> trend,
                           List<LeaderEntry> leaderboard, Heatmap heatmap, List<PulseDAO.EventFill> topEvents) {
    }

    private static final DateTimeFormatter SLOT_DAY = DateTimeFormatter.ofPattern("d MMM");
    private static final DateTimeFormatter SLOT_TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final PulseDAO dao;

    public PulseService() {
        this(new PulseDAO());
    }

    public PulseService(PulseDAO dao) {
        this.dao = dao;
    }

    /** Everything the analytics dashboard shows; null when there is no fest yet. */
    public Snapshot snapshot() {
        Integer festId = dao.currentFestId();
        if (festId == null) return null;
        return new Snapshot("Fest #" + festId, dao.liveCounts(festId), dao.registrationsPerDay(festId),
                rank(dao.collegeStats(festId)), heatmap(dao.slotLoads(festId)), dao.eventFill(festId, 8));
    }

    /** Leaderboard only (the public screen); empty when there is no fest yet. */
    public List<LeaderEntry> leaderboard() {
        Integer festId = dao.currentFestId();
        return festId == null ? List.of() : rank(dao.collegeStats(festId));
    }

    /** Ranks colleges by points; equal points share a rank. Colleges with no activity are left out. */
    public static List<LeaderEntry> rank(List<PulseDAO.CollegeRow> rows) {
        List<LeaderEntry> unranked = new ArrayList<>();
        for (PulseDAO.CollegeRow r : rows) {
            int points = r.firsts() * POINTS_FIRST + r.seconds() * POINTS_SECOND + r.thirds() * POINTS_THIRD
                    + r.attended() * POINTS_ATTENDED;
            if (points == 0 && r.registrations() == 0) continue;
            unranked.add(new LeaderEntry(0, r.college(), points, r.participants(), r.attended(),
                    r.firsts(), r.seconds(), r.thirds()));
        }
        unranked.sort(Comparator.comparingInt(LeaderEntry::points).reversed().thenComparing(LeaderEntry::college));
        List<LeaderEntry> out = new ArrayList<>();
        int rank = 0;
        for (int i = 0; i < unranked.size(); i++) {
            LeaderEntry e = unranked.get(i);
            if (i == 0 || e.points() != unranked.get(i - 1).points()) rank = i + 1;
            out.add(new LeaderEntry(rank, e.college(), e.points(), e.participants(), e.attended(),
                    e.firsts(), e.seconds(), e.thirds()));
        }
        return out;
    }

    /** Pivots slot loads into a venue x (date, start time) grid; events sharing a venue and slot add up. */
    public static Heatmap heatmap(List<PulseDAO.SlotLoad> loads) {
        TreeSet<String> venues = new TreeSet<>();
        TreeMap<String, String> slotKeys = new TreeMap<>();   // sortable key -> label
        for (PulseDAO.SlotLoad l : loads) {
            venues.add(l.venue());
            slotKeys.put(slotKey(l.date(), l.start()), l.date().format(SLOT_DAY) + " " + l.start().format(SLOT_TIME));
        }
        List<String> venueList = new ArrayList<>(venues);
        List<String> keys = new ArrayList<>(slotKeys.keySet());
        int[][] values = new int[venueList.size()][keys.size()];
        for (int[] row : values) java.util.Arrays.fill(row, -1);
        int max = 0;
        for (PulseDAO.SlotLoad l : loads) {
            int r = venueList.indexOf(l.venue());
            int c = keys.indexOf(slotKey(l.date(), l.start()));
            values[r][c] = Math.max(0, values[r][c]) + l.registrations();
            max = Math.max(max, values[r][c]);
        }
        return new Heatmap(venueList, new ArrayList<>(slotKeys.values()), values, max);
    }

    private static String slotKey(LocalDate date, LocalTime start) {
        return date + "T" + start;
    }
}
