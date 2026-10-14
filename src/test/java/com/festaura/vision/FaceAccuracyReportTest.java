package com.festaura.vision;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the accuracy report maths on synthetic embeddings (two tight clusters), independent of real photos. */
class FaceAccuracyReportTest {

    private static float[] base(long seed) {
        Random r = new Random(seed);
        float[] v = new float[FaceMatcher.EMBEDDING_SIZE];
        for (int i = 0; i < v.length; i++) v[i] = (float) r.nextGaussian();
        return v;
    }

    private static List<FaceAccuracyTest.Scored> cluster(float[] centre, int n, double noise, String prefix) {
        Random r = new Random(centre.length + prefix.hashCode());
        List<FaceAccuracyTest.Scored> list = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            float[] v = centre.clone();
            for (int i = 0; i < v.length; i++) v[i] += (float) (r.nextGaussian() * noise);
            list.add(new FaceAccuracyTest.Scored(prefix + k + ".jpg", FaceAnalyzer.Analysis.accept(v), v));
        }
        return list;
    }

    @Test
    void separableClustersReportZeroErrorsAtDefaultThreshold() {
        List<FaceAccuracyTest.Scored> me = cluster(base(1), 5, 0.4, "me");
        List<FaceAccuracyTest.Scored> other = cluster(base(2), 4, 0.4, "other");

        String report = FaceAccuracyTest.analyse(me, other);

        assertTrue(report.contains("(b) Enrolled: me0.jpg"), report);
        assertTrue(report.contains("=> 4 of 4 of my other photos accepted"), report);
        assertTrue(report.contains("=> 0 of 4 photos wrongly accepted"), report);
        assertTrue(report.contains("(d) Threshold sweep"));
        assertTrue(report.contains("classes are separable"), report);
        // every threshold row from 0.20 to 0.60 is present
        for (String t : new String[]{"0.20", "0.25", "0.30", "0.35", "0.40", "0.45", "0.50", "0.55", "0.60"}) {
            assertTrue(report.contains("    " + t + "      |"), "missing row " + t + "\n" + report);
        }
    }

    @Test
    void sweepCountsErrorsAtExtremeThresholds() {
        List<FaceAccuracyTest.Scored> me = cluster(base(1), 5, 0.4, "me");
        List<FaceAccuracyTest.Scored> other = cluster(base(2), 4, 0.4, "other");
        String report = FaceAccuracyTest.analyse(me, other);
        // at 0.60 the genuine pairs (similarity ~0.85) still pass, and impostors (~0.0) never do
        String row060 = report.lines().filter(l -> l.trim().startsWith("0.60")).findFirst().orElseThrow();
        assertTrue(row060.contains("0 / 4"), row060);
    }

    @Test
    void overlappingPeopleAreReportedAsOverlap() {
        float[] same = base(7);
        List<FaceAccuracyTest.Scored> me = cluster(same, 4, 0.2, "me");
        List<FaceAccuracyTest.Scored> lookalike = cluster(same, 3, 0.2, "twin");
        String report = FaceAccuracyTest.analyse(me, lookalike);
        assertTrue(report.contains("=> 3 of 3 photos wrongly accepted"), report);
        assertTrue(report.contains("overlap"), report);
    }
}
