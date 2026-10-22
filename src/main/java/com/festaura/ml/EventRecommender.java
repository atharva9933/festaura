package com.festaura.ml;

import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.EuclideanDistance;
import weka.core.Instance;
import weka.core.Instances;
import weka.core.neighboursearch.LinearNNSearch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Recommended for You": finds the k participants whose category mix is closest (Weka KNN), then
 * scores open events by what those neighbours joined, the user's own category taste and what
 * the user's college mates joined.
 */
public class EventRecommender {

    /** An event that can be recommended. */
    public record Candidate(int eventId, int categoryId) {
    }

    public record Scored(int eventId, double score) {
    }

    private static final double W_NEIGHBOURS = 0.5;
    private static final double W_CATEGORY = 0.3;
    private static final double W_COLLEGE = 0.2;

    private final int k;

    public EventRecommender() {
        this(10);
    }

    public EventRecommender(int k) {
        this.k = k;
    }

    /**
     * @param categoryIds   category order used by the vectors in {@code countsByUser}
     * @param countsByUser  userId -> registrations per category
     * @param eventsByUser  userId -> events they registered for (any fest)
     * @param collegeByUser userId -> collegeId (users without a college may be absent)
     */
    public List<Scored> recommend(int userId, List<Integer> categoryIds, Map<Integer, double[]> countsByUser,
                                  Map<Integer, Set<Integer>> eventsByUser, Map<Integer, Integer> collegeByUser,
                                  List<Candidate> candidates, int limit) {
        Set<Integer> mine = eventsByUser.getOrDefault(userId, Set.of());
        List<Candidate> open = candidates.stream().filter(c -> !mine.contains(c.eventId())).toList();
        if (open.isEmpty()) return List.of();

        double[] myMix = share(countsByUser.get(userId), categoryIds.size());
        Map<Integer, Double> neighbourWeight = neighbours(userId, categoryIds, countsByUser, myMix);
        double weightSum = neighbourWeight.values().stream().mapToDouble(Double::doubleValue).sum();

        Integer myCollege = collegeByUser.get(userId);
        List<Integer> collegeMates = new ArrayList<>();
        if (myCollege != null) {
            collegeByUser.forEach((uid, col) -> {
                if (col.equals(myCollege) && uid != userId) collegeMates.add(uid);
            });
        }

        List<Scored> scored = new ArrayList<>();
        for (Candidate c : open) {
            double fromNeighbours = 0;
            for (var n : neighbourWeight.entrySet()) {
                if (eventsByUser.getOrDefault(n.getKey(), Set.of()).contains(c.eventId())) fromNeighbours += n.getValue();
            }
            fromNeighbours = weightSum > 0 ? fromNeighbours / weightSum : 0;

            int idx = categoryIds.indexOf(c.categoryId());
            double category = idx >= 0 ? myMix[idx] : 0;

            double college = 0;
            if (!collegeMates.isEmpty()) {
                long joined = collegeMates.stream()
                        .filter(m -> eventsByUser.getOrDefault(m, Set.of()).contains(c.eventId())).count();
                college = (double) joined / collegeMates.size();
            }
            scored.add(new Scored(c.eventId(),
                    W_NEIGHBOURS * fromNeighbours + W_CATEGORY * category + W_COLLEGE * college));
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return scored.size() > limit ? scored.subList(0, limit) : scored;
    }

    /** userId -> similarity weight (1 / (1 + distance)) of the k nearest other participants. */
    private Map<Integer, Double> neighbours(int userId, List<Integer> categoryIds,
                                            Map<Integer, double[]> countsByUser, double[] myMix) {
        int n = categoryIds.size();
        ArrayList<Attribute> attrs = new ArrayList<>();
        for (Integer id : categoryIds) attrs.add(new Attribute("cat" + id));
        attrs.add(new Attribute("uid"));
        Instances data = new Instances("participants", attrs, countsByUser.size());
        for (var e : countsByUser.entrySet()) {
            if (e.getKey() == userId) continue;
            double[] vals = new double[n + 1];
            System.arraycopy(share(e.getValue(), n), 0, vals, 0, n);
            vals[n] = e.getKey();
            data.add(new DenseInstance(1.0, vals));
        }
        if (data.isEmpty()) return Map.of();

        try {
            EuclideanDistance distance = new EuclideanDistance(data);
            distance.setAttributeIndices("1-" + n);
            distance.setDontNormalize(true);
            LinearNNSearch search = new LinearNNSearch();
            search.setDistanceFunction(distance);
            search.setInstances(data);

            double[] q = new double[n + 1];
            System.arraycopy(myMix, 0, q, 0, n);
            Instance query = new DenseInstance(1.0, q);
            query.setDataset(data);

            Instances near = search.kNearestNeighbours(query, Math.min(k, data.numInstances()));
            double[] dists = search.getDistances();
            Map<Integer, Double> out = new HashMap<>();
            for (int i = 0; i < near.numInstances(); i++) {
                out.put((int) near.instance(i).value(n), 1.0 / (1.0 + dists[i]));
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Recommendation failed: " + e.getMessage(), e);
        }
    }

    static double[] share(double[] counts, int n) {
        double[] out = new double[n];
        if (counts == null) return out;
        double sum = 0;
        for (double c : counts) sum += c;
        if (sum <= 0) return out;
        for (int i = 0; i < n; i++) out[i] = counts[i] / sum;
        return out;
    }
}
