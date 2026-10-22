package com.festaura.ml;

import weka.classifiers.Evaluation;
import weka.classifiers.trees.J48;
import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.Instance;
import weka.core.Instances;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** J48 decision tree that predicts whether a registered participant will actually show up. */
public class NoShowPredictor {

    /** Probability (0..1) that the participant attends the event. */
    public record Prediction(int userId, int eventId, double probShow) {
        public boolean likely() {
            return probShow >= 0.5;
        }
    }

    /** {@code accuracy} is the 10-fold cross-validated accuracy, NaN when there was too little data. */
    public record Result(List<Prediction> predictions, double accuracy, boolean modelUsed) {
    }

    private static final int MIN_TRAINING_ROWS = 30;
    private static final int MIN_ROWS_FOR_CV = 50;
    private static final double PRIOR_RATE = 0.5;

    private final long seed;

    public NoShowPredictor() {
        this(1L);
    }

    public NoShowPredictor(long seed) {
        this.seed = seed;
    }

    /**
     * @param history  registrations of finished events, with the attendance outcome
     * @param upcoming registrations of events still to happen
     */
    public Result predict(List<RegRecord> history, List<RegRecord> upcoming) {
        if (upcoming.isEmpty()) return new Result(List.of(), Double.NaN, false);

        Map<Integer, int[]> attendByUser = new HashMap<>();   // userId -> {attended, total}
        for (RegRecord r : history) {
            int[] a = attendByUser.computeIfAbsent(r.userId(), k -> new int[2]);
            a[0] += r.attended() ? 1 : 0;
            a[1]++;
        }
        Map<Integer, Map<Integer, Integer>> catCounts = new HashMap<>();   // userId -> categoryId -> regs
        Map<Integer, Integer> totals = new HashMap<>();
        for (List<RegRecord> list : List.of(history, upcoming)) {
            for (RegRecord r : list) {
                catCounts.computeIfAbsent(r.userId(), k -> new HashMap<>()).merge(r.categoryId(), 1, Integer::sum);
                totals.merge(r.userId(), 1, Integer::sum);
            }
        }

        long attendedTotal = history.stream().filter(RegRecord::attended).count();
        boolean bothClasses = attendedTotal > 0 && attendedTotal < history.size();
        if (history.size() < MIN_TRAINING_ROWS || !bothClasses) {
            double rate = history.isEmpty() ? PRIOR_RATE : (double) attendedTotal / history.size();
            List<Prediction> flat = new ArrayList<>();
            for (RegRecord r : upcoming) flat.add(new Prediction(r.userId(), r.eventId(), rate));
            return new Result(flat, Double.NaN, false);
        }

        List<String> categories = new ArrayList<>();
        for (List<RegRecord> list : List.of(history, upcoming)) {
            for (RegRecord r : list) {
                String c = "c" + r.categoryId();
                if (!categories.contains(c)) categories.add(c);
            }
        }
        ArrayList<Attribute> attrs = new ArrayList<>();
        attrs.add(new Attribute("leadDays"));
        attrs.add(new Attribute("pastAttendance"));
        attrs.add(new Attribute("categoryShare"));
        attrs.add(new Attribute("fee"));
        attrs.add(new Attribute("category", categories));
        attrs.add(new Attribute("outcome", List.of("SHOW", "NOSHOW")));

        Instances train = new Instances("attendance", attrs, history.size());
        train.setClassIndex(attrs.size() - 1);
        for (RegRecord r : history) {
            Instance row = row(train, r, attendByUser, catCounts, totals, true);
            row.setClassValue(r.attended() ? "SHOW" : "NOSHOW");
            train.add(row);
        }

        try {
            J48 tree = new J48();
            tree.setMinNumObj(5);
            tree.buildClassifier(train);

            double accuracy = Double.NaN;
            if (history.size() >= MIN_ROWS_FOR_CV) {
                Evaluation eval = new Evaluation(train);
                eval.crossValidateModel(new J48(), train, 10, new Random(seed));
                accuracy = eval.pctCorrect() / 100.0;
            }

            int show = train.classAttribute().indexOfValue("SHOW");
            List<Prediction> out = new ArrayList<>();
            for (RegRecord r : upcoming) {
                Instance row = row(train, r, attendByUser, catCounts, totals, false);
                out.add(new Prediction(r.userId(), r.eventId(), tree.distributionForInstance(row)[show]));
            }
            return new Result(out, accuracy, true);
        } catch (Exception e) {
            throw new IllegalStateException("No-show model failed: " + e.getMessage(), e);
        }
    }

    private static Instance row(Instances header, RegRecord r, Map<Integer, int[]> attendByUser,
                                Map<Integer, Map<Integer, Integer>> catCounts, Map<Integer, Integer> totals,
                                boolean training) {
        // attendance rate and category share exclude the row itself so training rows don't leak their own label
        int[] a = attendByUser.getOrDefault(r.userId(), new int[2]);
        int attended = a[0] - (training && r.attended() ? 1 : 0);
        int total = a[1] - (training ? 1 : 0);
        double past = total > 0 ? (double) attended / total : PRIOR_RATE;

        int userRegs = totals.getOrDefault(r.userId(), 0) - 1;
        int inCategory = catCounts.getOrDefault(r.userId(), Map.of()).getOrDefault(r.categoryId(), 0) - 1;
        double share = userRegs > 0 ? (double) inCategory / userRegs : 0;

        Instance row = new DenseInstance(header.numAttributes());
        row.setDataset(header);
        row.setValue(0, r.leadDays());
        row.setValue(1, past);
        row.setValue(2, share);
        row.setValue(3, r.fee());
        row.setValue(4, "c" + r.categoryId());
        return row;
    }
}
