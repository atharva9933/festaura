package com.festaura.service;

import com.festaura.dao.CategoryDAO;
import com.festaura.dao.MlDAO;
import com.festaura.ml.EventRecommender;
import com.festaura.ml.FootfallEstimator;
import com.festaura.ml.InterestClusterer;
import com.festaura.ml.NoShowPredictor;
import com.festaura.ml.RegRecord;
import com.festaura.model.EventCategory;
import com.festaura.model.User;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** FestAura Mind: recommendations (KNN), no-show forecast (J48), interest clusters (K-Means), sponsor ROI. */
public class MindService {

    public record Recommendation(int eventId, String eventName, String category, double score) {
    }

    public record TrainingReport(Map<String, Integer> clusterSizes, int predictions, double accuracy, boolean modelUsed) {
    }

    public record Forecast(int registered, double expectedAttendance, List<MlDAO.ForecastRow> rows) {
    }

    public record SponsorEstimate(FootfallEstimator.Estimate footfall, int colleges) {
    }

    private static final int RECOMMENDATION_LIMIT = 5;

    private final MlDAO mlDAO;
    private final CategoryDAO categoryDAO;

    public MindService() {
        this(new MlDAO(), new CategoryDAO());
    }

    public MindService(MlDAO mlDAO, CategoryDAO categoryDAO) {
        this.mlDAO = mlDAO;
        this.categoryDAO = categoryDAO;
    }

    /** Top open events for this participant; also stored in ml_recommendations. */
    public List<Recommendation> recommendFor(User user) {
        List<MlDAO.OpenEvent> open = mlDAO.openEvents();
        if (open.isEmpty()) return List.of();

        List<EventCategory> categories = categoryDAO.findAll();
        List<Integer> categoryIds = categories.stream().map(EventCategory::getCategoryId).toList();
        List<MlDAO.RegRow> rows = mlDAO.registrationRows();

        List<EventRecommender.Scored> scored = new EventRecommender().recommend(
                user.getUserId(), categoryIds, categoryCounts(rows, categoryIds), eventsByUser(rows),
                mlDAO.participantColleges(),
                open.stream().map(e -> new EventRecommender.Candidate(e.eventId(), e.categoryId())).toList(),
                RECOMMENDATION_LIMIT);

        Map<Integer, MlDAO.OpenEvent> byId = new HashMap<>();
        open.forEach(e -> byId.put(e.eventId(), e));
        Map<Integer, Double> toSave = new LinkedHashMap<>();
        List<Recommendation> out = new java.util.ArrayList<>();
        for (var s : scored) {
            MlDAO.OpenEvent e = byId.get(s.eventId());
            out.add(new Recommendation(e.eventId(), e.name(), e.categoryName(), s.score()));
            toSave.put(e.eventId(), s.score());
        }
        mlDAO.replaceRecommendations(user.getUserId(), toSave, "KNN");
        return out;
    }

    /** Retrains clusters and the no-show model on current data and stores both results. */
    public TrainingReport retrain() {
        List<EventCategory> categories = categoryDAO.findAll();
        List<Integer> categoryIds = categories.stream().map(EventCategory::getCategoryId).toList();
        List<String> categoryNames = categories.stream().map(EventCategory::getCategoryName).toList();
        List<MlDAO.RegRow> rows = mlDAO.registrationRows();

        Map<Integer, String> labels = new InterestClusterer().cluster(categoryCounts(rows, categoryIds), categoryNames);
        mlDAO.replaceClusters(labels);
        Map<String, Integer> sizes = new LinkedHashMap<>();
        labels.values().stream().sorted().forEach(l -> sizes.merge(l, 1, Integer::sum));

        List<RegRecord> history = rows.stream().filter(MlDAO.RegRow::finished).map(MlDAO.RegRow::record).toList();
        List<RegRecord> upcoming = rows.stream().filter(r -> !r.finished()).map(MlDAO.RegRow::record).toList();
        NoShowPredictor.Result result = new NoShowPredictor().predict(history, upcoming);
        mlDAO.replacePredictions(result.predictions());

        return new TrainingReport(sizes, result.predictions().size(), result.accuracy(), result.modelUsed());
    }

    /** "Expected attendance: 67 out of 90 registered" for one event, from the saved predictions. */
    public Forecast forecast(int eventId) {
        List<MlDAO.ForecastRow> rows = mlDAO.forecastFor(eventId);
        double expected = rows.stream().mapToDouble(MlDAO.ForecastRow::probShow).sum();
        return new Forecast(rows.size(), expected, rows);
    }

    public List<MlDAO.UpcomingEvent> predictedEvents() {
        return mlDAO.predictedEvents();
    }

    public List<MlDAO.ClusterCount> clusterCounts() {
        return mlDAO.clusterCounts();
    }

    /** Expected footfall range and college reach for sponsors; trains first if nothing is stored yet. */
    public SponsorEstimate sponsorEstimate() {
        Map<Integer, List<Double>> probs = mlDAO.savedProbabilitiesByUser();
        if (probs.isEmpty()) {
            retrain();
            probs = mlDAO.savedProbabilitiesByUser();
        }
        return new SponsorEstimate(FootfallEstimator.estimate(probs), mlDAO.predictedCollegeCount());
    }

    private static Map<Integer, double[]> categoryCounts(List<MlDAO.RegRow> rows, List<Integer> categoryIds) {
        Map<Integer, double[]> out = new HashMap<>();
        for (MlDAO.RegRow r : rows) {
            int idx = categoryIds.indexOf(r.record().categoryId());
            if (idx >= 0) out.computeIfAbsent(r.record().userId(), k -> new double[categoryIds.size()])[idx]++;
        }
        return out;
    }

    private static Map<Integer, Set<Integer>> eventsByUser(List<MlDAO.RegRow> rows) {
        Map<Integer, Set<Integer>> out = new HashMap<>();
        for (MlDAO.RegRow r : rows) {
            out.computeIfAbsent(r.record().userId(), k -> new HashSet<>()).add(r.record().eventId());
        }
        return out;
    }
}
