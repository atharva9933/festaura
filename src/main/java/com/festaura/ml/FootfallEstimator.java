package com.festaura.ml;

import java.util.Collection;
import java.util.Map;

/**
 * Sponsor ROI: turns per-registration show probabilities into an expected footfall with a
 * normal-approximation confidence range (sum of independent Bernoulli outcomes).
 */
public final class FootfallEstimator {

    /** Assumed number of people each attendee shares the brand with (an assumption, shown as such in the UI). */
    public static final double REACH_MULTIPLIER = 3.0;
    /** z-value for a two-sided 90% interval. */
    private static final double Z90 = 1.645;

    public record Estimate(double expected, int low, int high, int confidencePct, int participants) {
        public long socialReach() {
            return Math.round(expected * REACH_MULTIPLIER);
        }
    }

    private FootfallEstimator() {
    }

    /**
     * @param showProbsByParticipant each participant's show probability for every event they registered for;
     *                               a participant counts once if they attend at least one
     */
    public static Estimate estimate(Map<Integer, ? extends Collection<Double>> showProbsByParticipant) {
        double mean = 0;
        double variance = 0;
        for (Collection<Double> probs : showProbsByParticipant.values()) {
            double allMiss = 1;
            for (double p : probs) allMiss *= 1 - Math.min(1, Math.max(0, p));
            double q = 1 - allMiss;
            mean += q;
            variance += q * (1 - q);
        }
        double margin = Z90 * Math.sqrt(variance);
        int n = showProbsByParticipant.size();
        int low = (int) Math.max(0, Math.floor(mean - margin));
        int high = (int) Math.min(n, Math.ceil(mean + margin));
        return new Estimate(mean, low, high, 90, n);
    }
}
