package com.festaura.vision;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;

/** Pure-Java face-embedding maths and storage format (no OpenCV needed, so it is unit-tested directly). */
public final class FaceMatcher {

    /** SFace cosine similarity at or above this means "same person". OpenCV recommends 0.363; a gate wants fewer false accepts. */
    public static final double MATCH_THRESHOLD = 0.40;
    public static final int EMBEDDING_SIZE = 128;
    private static final String FORMAT_PREFIX = "SFACE1:";

    /** One enrolled face: whose it is and its embedding. */
    public record Enrolled(int userId, String name, float[] embedding) {
    }

    /** Best candidate for a live face, and whether it clears the threshold. */
    public record Match(Enrolled who, double similarity, boolean accepted) {
    }

    private FaceMatcher() {
    }

    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) {
            throw new IllegalArgumentException("Embeddings must be non-empty and the same length");
        }
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            na += (double) a[i] * a[i];
            nb += (double) b[i] * b[i];
        }
        if (na == 0 || nb == 0) return 0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    /**
     * The closest enrolled face to the probe, or null if nobody is enrolled. Also refuses an
     * ambiguous win: if the runner-up is nearly as similar, the match is not accepted.
     */
    public static Match best(float[] probe, List<Enrolled> gallery) {
        Enrolled best = null, second = null;
        double bestSim = -2, secondSim = -2;
        for (Enrolled e : gallery) {
            if (e.embedding() == null || e.embedding().length != probe.length) continue;
            double sim = cosine(probe, e.embedding());
            if (sim > bestSim) {
                second = best;
                secondSim = bestSim;
                best = e;
                bestSim = sim;
            } else if (sim > secondSim) {
                second = e;
                secondSim = sim;
            }
        }
        if (best == null) return null;
        boolean ambiguous = second != null && second.userId() != best.userId()
                && secondSim >= MATCH_THRESHOLD && bestSim - secondSim < 0.05;
        return new Match(best, bestSim, bestSim >= MATCH_THRESHOLD && !ambiguous);
    }

    /** "SFACE1:" + Base64 of little-endian float32s; fits the face_encodings.encoding_data LONGTEXT column. */
    public static String serialize(float[] embedding) {
        ByteBuffer buf = ByteBuffer.allocate(embedding.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : embedding) buf.putFloat(f);
        return FORMAT_PREFIX + Base64.getEncoder().encodeToString(buf.array());
    }

    /** Inverse of {@link #serialize}; null if the text isn't in our format (e.g. from another model). */
    public static float[] deserialize(String text) {
        if (text == null || !text.startsWith(FORMAT_PREFIX)) return null;
        try {
            byte[] raw = Base64.getDecoder().decode(text.substring(FORMAT_PREFIX.length()));
            if (raw.length != EMBEDDING_SIZE * 4) return null;
            ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            float[] out = new float[raw.length / 4];
            for (int i = 0; i < out.length; i++) out[i] = buf.getFloat();
            return out;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
