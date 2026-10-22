package com.festaura.service;

import com.festaura.dao.CategoryDAO;
import com.festaura.dao.MlDAO;
import com.festaura.ml.NoShowPredictor;
import com.festaura.ml.RegRecord;
import com.festaura.model.EventCategory;
import com.festaura.model.User;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MindServiceTest {

    static class FakeCategoryDAO extends CategoryDAO {
        @Override
        public List<EventCategory> findAll() {
            return List.of(new EventCategory(1, "Technical"), new EventCategory(2, "Cultural"));
        }
    }

    static class FakeMlDAO extends MlDAO {
        List<RegRow> rows = new ArrayList<>();
        List<OpenEvent> open = new ArrayList<>();
        Map<Integer, Double> savedRecs;
        Map<Integer, String> savedClusters;
        List<NoShowPredictor.Prediction> savedPredictions = new ArrayList<>();
        List<ForecastRow> forecastRows = new ArrayList<>();

        @Override public List<RegRow> registrationRows() { return rows; }
        @Override public Map<Integer, Integer> participantColleges() { return Map.of(); }
        @Override public List<OpenEvent> openEvents() { return open; }
        @Override public void replaceRecommendations(int userId, Map<Integer, Double> scores, String algorithm) { savedRecs = scores; }
        @Override public void replaceClusters(Map<Integer, String> labels) { savedClusters = labels; }
        @Override public void replacePredictions(List<NoShowPredictor.Prediction> p) { savedPredictions = p; }
        @Override public List<ForecastRow> forecastFor(int eventId) { return forecastRows; }
        @Override public int predictedCollegeCount() { return 4; }
        @Override public Map<Integer, List<Double>> savedProbabilitiesByUser() {
            Map<Integer, List<Double>> out = new HashMap<>();
            for (var p : savedPredictions) out.computeIfAbsent(p.userId(), k -> new ArrayList<>()).add(p.probShow());
            return out;
        }
    }

    private static MlDAO.RegRow row(int user, int event, int category, boolean finished, boolean attended) {
        return new MlDAO.RegRow(new RegRecord(user, event, category, 0, LocalDateTime.of(2026, 8, 1, 9, 0),
                LocalDate.of(2026, 9, 1), attended), finished);
    }

    private static User user(int id) {
        User u = new User();
        u.setUserId(id);
        return u;
    }

    @Test
    void recommendFromOpenEventsStoresAndReturnsRanking() {
        FakeMlDAO dao = new FakeMlDAO();
        dao.open = List.of(new MlDAO.OpenEvent(20, 1, "Code Clash", "Technical"), new MlDAO.OpenEvent(30, 2, "Group Dance", "Cultural"));
        for (int u = 1; u <= 6; u++) {
            dao.rows.add(row(u, 10, 1, false, false));
            if (u > 1) dao.rows.add(row(u, 20, 1, false, false));
        }

        List<MindService.Recommendation> recs = new MindService(dao, new FakeCategoryDAO()).recommendFor(user(1));

        assertEquals("Code Clash", recs.get(0).eventName());
        assertEquals("Technical", recs.get(0).category());
        assertTrue(dao.savedRecs.containsKey(20));
    }

    @Test
    void noOpenEventsMeansNothingToRecommend() {
        FakeMlDAO dao = new FakeMlDAO();
        assertTrue(new MindService(dao, new FakeCategoryDAO()).recommendFor(user(1)).isEmpty());
        assertEquals(null, dao.savedRecs);
    }

    @Test
    void retrainSavesClustersAndPredictionsForUpcomingRegistrationsOnly() {
        FakeMlDAO dao = new FakeMlDAO();
        for (int u = 1; u <= 10; u++) {
            for (int e = 1; e <= 5; e++) dao.rows.add(row(u, e, 1 + u % 2, true, u <= 5));
            dao.rows.add(row(u, 100, 1 + u % 2, false, false));
        }

        MindService.TrainingReport report = new MindService(dao, new FakeCategoryDAO()).retrain();

        assertEquals(10, report.predictions());
        assertEquals(10, dao.savedPredictions.size());
        assertTrue(dao.savedPredictions.stream().allMatch(p -> p.eventId() == 100));
        assertEquals(10, dao.savedClusters.size());
        assertEquals(10, report.clusterSizes().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void forecastSumsShowProbabilities() {
        FakeMlDAO dao = new FakeMlDAO();
        dao.forecastRows = List.of(new MlDAO.ForecastRow("A", "X", 0.25), new MlDAO.ForecastRow("B", "X", 0.75),
                new MlDAO.ForecastRow("C", "Y", 1.0));

        MindService.Forecast f = new MindService(dao, new FakeCategoryDAO()).forecast(5);

        assertEquals(3, f.registered());
        assertEquals(2.0, f.expectedAttendance(), 1e-9);
    }

    @Test
    void sponsorEstimateTrainsFirstWhenNothingIsStored() {
        FakeMlDAO dao = new FakeMlDAO();
        for (int u = 1; u <= 10; u++) {
            for (int e = 1; e <= 5; e++) dao.rows.add(row(u, e, 1, true, u <= 5));
            dao.rows.add(row(u, 100, 1, false, false));
        }

        MindService.SponsorEstimate est = new MindService(dao, new FakeCategoryDAO()).sponsorEstimate();

        assertFalse(dao.savedPredictions.isEmpty());
        assertEquals(10, est.footfall().participants());
        assertEquals(4, est.colleges());
        assertTrue(est.footfall().expected() > 0 && est.footfall().expected() <= 10);
    }
}
