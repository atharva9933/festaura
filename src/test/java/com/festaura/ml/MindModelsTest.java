package com.festaura.ml;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MindModelsTest {

    private static final LocalDate EVENT_DAY = LocalDate.of(2026, 9, 10);

    private static RegRecord reg(int user, int event, int category, boolean attended) {
        return new RegRecord(user, event, category, 100, LocalDateTime.of(2026, 8, 20, 10, 0), EVENT_DAY, attended);
    }

    // ---------- NoShowPredictor ----------

    @Test
    void noShowModelLearnsThatReliableAttendeesShowUp() {
        List<RegRecord> history = new ArrayList<>();
        for (int u = 1; u <= 20; u++) {
            for (int e = 1; e <= 8; e++) history.add(reg(u, e, 1 + e % 2, u <= 10));   // users 1-10 always attend, 11-20 never
        }
        List<RegRecord> upcoming = List.of(reg(1, 100, 1, false), reg(11, 100, 1, false));

        NoShowPredictor.Result result = new NoShowPredictor().predict(history, upcoming);

        assertTrue(result.modelUsed());
        assertEquals(2, result.predictions().size());
        NoShowPredictor.Prediction reliable = result.predictions().get(0);
        NoShowPredictor.Prediction flaky = result.predictions().get(1);
        assertTrue(reliable.likely());
        assertFalse(flaky.likely());
        assertTrue(result.accuracy() > 0.9, "accuracy was " + result.accuracy());
    }

    @Test
    void noShowFallsBackToHistoricalRateWhenDataIsTooThin() {
        List<RegRecord> history = List.of(reg(1, 1, 1, true), reg(2, 1, 1, false), reg(3, 1, 1, true), reg(4, 1, 1, true));

        NoShowPredictor.Result result = new NoShowPredictor().predict(history, List.of(reg(9, 2, 1, false)));

        assertFalse(result.modelUsed());
        assertEquals(0.75, result.predictions().get(0).probShow(), 1e-9);
    }

    @Test
    void noShowWithNoHistoryUsesNeutralPrior() {
        NoShowPredictor.Result result = new NoShowPredictor().predict(List.of(), List.of(reg(1, 1, 1, false)));
        assertEquals(0.5, result.predictions().get(0).probShow(), 1e-9);
    }

    @Test
    void noShowWithNothingUpcomingReturnsNothing() {
        assertTrue(new NoShowPredictor().predict(List.of(reg(1, 1, 1, true)), List.of()).predictions().isEmpty());
    }

    @Test
    void leadDaysNeverNegative() {
        RegRecord late = new RegRecord(1, 1, 1, 0, LocalDateTime.of(2026, 9, 12, 9, 0), EVENT_DAY, true);
        assertEquals(0, late.leadDays());
        assertEquals(21, reg(1, 1, 1, true).leadDays());
    }

    // ---------- FootfallEstimator ----------

    @Test
    void footfallIsExactWhenEveryoneIsCertain() {
        FootfallEstimator.Estimate e = FootfallEstimator.estimate(Map.of(1, List.of(1.0), 2, List.of(1.0), 3, List.of(0.0)));
        assertEquals(2.0, e.expected(), 1e-9);
        assertEquals(2, e.low());
        assertEquals(2, e.high());
        assertEquals(3, e.participants());
        assertEquals(6, e.socialReach());
    }

    @Test
    void footfallRangeBracketsTheMeanAndStaysWithinParticipants() {
        Map<Integer, List<Double>> probs = new HashMap<>();
        for (int i = 0; i < 100; i++) probs.put(i, List.of(0.6, 0.5));   // each attends at least one with p = 0.8
        FootfallEstimator.Estimate e = FootfallEstimator.estimate(probs);
        assertEquals(80.0, e.expected(), 1e-9);
        assertTrue(e.low() < 80 && e.high() > 80);
        assertTrue(e.high() <= 100 && e.low() >= 0);
        assertEquals(90, e.confidencePct());
    }

    // ---------- InterestClusterer ----------

    @Test
    void clustersGroupSimilarInterestsAndNameThemByDominantCategory() {
        Map<Integer, double[]> counts = new HashMap<>();
        for (int u = 1; u <= 10; u++) counts.put(u, new double[]{9, 1, 0, 0});          // technical
        for (int u = 11; u <= 20; u++) counts.put(u, new double[]{0, 9, 1, 0});         // cultural
        for (int u = 21; u <= 30; u++) counts.put(u, new double[]{0, 0, 9, 1});         // sports
        for (int u = 31; u <= 40; u++) counts.put(u, new double[]{3, 2, 3, 2});         // balanced
        counts.put(99, new double[]{0, 0, 0, 0});                                       // no history
        List<String> names = List.of("Technical", "Cultural", "Sports", "Literary");

        Map<Integer, String> labels = new InterestClusterer().cluster(counts, names);

        assertFalse(labels.containsKey(99));
        assertEquals("Tech Enthusiasts", labels.get(1));
        assertEquals(labels.get(1), labels.get(10));
        assertEquals("Cultural Stars", labels.get(11));
        assertEquals("Sports Focused", labels.get(21));
        assertEquals("All-Rounders", labels.get(31));
        assertNotEquals(labels.get(1), labels.get(11));
    }

    @Test
    void clusteringNothingGivesNothing() {
        assertTrue(new InterestClusterer().cluster(Map.of(), List.of("Technical")).isEmpty());
    }

    // ---------- EventRecommender ----------

    @Test
    void recommendsWhatSimilarParticipantsJoinedAndSkipsWhatTheUserAlreadyHas() {
        List<Integer> cats = List.of(1, 2);
        Map<Integer, double[]> counts = new HashMap<>();
        Map<Integer, Set<Integer>> events = new HashMap<>();
        counts.put(1, new double[]{4, 0});                      // the user: technical fan
        events.put(1, new HashSet<>(Set.of(10, 11)));
        for (int u = 2; u <= 6; u++) {                          // technical neighbours, all joined event 20
            counts.put(u, new double[]{4, 0});
            events.put(u, new HashSet<>(Set.of(10, 11, 20)));
        }
        for (int u = 7; u <= 12; u++) {                         // cultural crowd, all joined event 30
            counts.put(u, new double[]{0, 4});
            events.put(u, new HashSet<>(Set.of(30)));
        }
        List<EventRecommender.Candidate> open = List.of(
                new EventRecommender.Candidate(10, 1),          // already joined
                new EventRecommender.Candidate(20, 1),
                new EventRecommender.Candidate(30, 2));

        List<EventRecommender.Scored> top = new EventRecommender(5).recommend(1, cats, counts, events, Map.of(), open, 5);

        assertEquals(2, top.size());
        assertEquals(20, top.get(0).eventId());
        assertEquals(30, top.get(1).eventId());
        assertTrue(top.get(0).score() > top.get(1).score());
    }

    @Test
    void collegeMatesInfluenceTheRanking() {
        List<Integer> cats = List.of(1, 2);
        Map<Integer, double[]> counts = new HashMap<>();
        Map<Integer, Set<Integer>> events = new HashMap<>();
        Map<Integer, Integer> college = new HashMap<>();
        counts.put(1, new double[]{0, 0});                      // brand-new user, no history
        college.put(1, 7);
        for (int u = 2; u <= 4; u++) {
            counts.put(u, new double[]{1, 1});
            events.put(u, new HashSet<>(Set.of(40)));
            college.put(u, 7);                                  // same college joined 40
        }
        List<EventRecommender.Candidate> open = List.of(new EventRecommender.Candidate(40, 1), new EventRecommender.Candidate(50, 1));

        List<EventRecommender.Scored> top = new EventRecommender().recommend(1, cats, counts, events, college, open, 5);

        assertEquals(40, top.get(0).eventId());
    }

    @Test
    void noOpenEventsMeansNoRecommendations() {
        assertTrue(new EventRecommender().recommend(1, List.of(1), Map.of(1, new double[]{1}), Map.of(), Map.of(), List.of(), 5).isEmpty());
    }
}
