package com.festaura.ml;

import weka.clusterers.SimpleKMeans;
import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.Instance;
import weka.core.Instances;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** K-Means over each participant's category mix; clusters are named after their dominant category. */
public class InterestClusterer {

    private static final double DOMINANT_SHARE = 0.45;

    private final int k;
    private final int seed;

    public InterestClusterer() {
        this(4, 42);
    }

    public InterestClusterer(int k, int seed) {
        this.k = k;
        this.seed = seed;
    }

    /**
     * @param registrationsByUser userId -> registrations per category (same order as {@code categoryNames})
     * @return userId -> cluster label; users without any registration are left out
     */
    public Map<Integer, String> cluster(Map<Integer, double[]> registrationsByUser, List<String> categoryNames) {
        Map<Integer, double[]> mix = new LinkedHashMap<>();
        registrationsByUser.forEach((uid, counts) -> {
            double sum = 0;
            for (double c : counts) sum += c;
            if (sum <= 0) return;
            double[] share = new double[counts.length];
            for (int i = 0; i < counts.length; i++) share[i] = counts[i] / sum;
            mix.put(uid, share);
        });
        if (mix.isEmpty()) return Map.of();

        ArrayList<Attribute> attrs = new ArrayList<>();
        for (String c : categoryNames) attrs.add(new Attribute(c));
        Instances data = new Instances("interests", attrs, mix.size());
        for (double[] share : mix.values()) data.add(new DenseInstance(1.0, share));

        try {
            SimpleKMeans km = new SimpleKMeans();
            km.setNumClusters(Math.min(k, mix.size()));
            km.setSeed(seed);
            km.setPreserveInstancesOrder(true);
            km.buildClusterer(data);

            Instances centroids = km.getClusterCentroids();
            List<String> labels = new ArrayList<>();
            Map<String, Integer> used = new HashMap<>();
            for (int c = 0; c < centroids.numInstances(); c++) {
                String base = label(centroids.instance(c), categoryNames);
                int n = used.merge(base, 1, Integer::sum);
                labels.add(n == 1 ? base : base + " " + n);
            }

            Map<Integer, String> out = new LinkedHashMap<>();
            int[] assignments = km.getAssignments();
            int i = 0;
            for (Integer uid : mix.keySet()) out.put(uid, labels.get(assignments[i++]));
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Clustering failed: " + e.getMessage(), e);
        }
    }

    static String label(Instance centroid, List<String> categoryNames) {
        int best = 0;
        for (int i = 1; i < categoryNames.size(); i++) {
            if (centroid.value(i) > centroid.value(best)) best = i;
        }
        if (centroid.value(best) < DOMINANT_SHARE) return "All-Rounders";
        String name = categoryNames.get(best);
        return switch (name.toLowerCase()) {
            case "technical" -> "Tech Enthusiasts";
            case "cultural" -> "Cultural Stars";
            case "sports" -> "Sports Focused";
            case "literary" -> "Literary Minds";
            default -> name + " Fans";
        };
    }
}
