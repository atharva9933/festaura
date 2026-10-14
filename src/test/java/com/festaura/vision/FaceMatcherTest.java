package com.festaura.vision;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaceMatcherTest {

    private static float[] random(long seed) {
        Random r = new Random(seed);
        float[] v = new float[FaceMatcher.EMBEDDING_SIZE];
        for (int i = 0; i < v.length; i++) v[i] = (float) r.nextGaussian();
        return v;
    }

    /** The vector with a bit of noise added: the "same person, another photo" case. */
    private static float[] noisy(float[] base, double amount, long seed) {
        Random r = new Random(seed);
        float[] v = base.clone();
        for (int i = 0; i < v.length; i++) v[i] += (float) (r.nextGaussian() * amount);
        return v;
    }

    @Test
    void cosineBasics() {
        float[] a = {1, 0, 0};
        assertEquals(1.0, FaceMatcher.cosine(a, new float[]{5, 0, 0}), 1e-9);
        assertEquals(0.0, FaceMatcher.cosine(a, new float[]{0, 3, 0}), 1e-9);
        assertEquals(-1.0, FaceMatcher.cosine(a, new float[]{-2, 0, 0}), 1e-9);
        assertEquals(0.0, FaceMatcher.cosine(a, new float[]{0, 0, 0}), 1e-9);
    }

    @Test
    void cosineRejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> FaceMatcher.cosine(new float[]{1}, new float[]{1, 2}));
        assertThrows(IllegalArgumentException.class, () -> FaceMatcher.cosine(null, new float[]{1}));
        assertThrows(IllegalArgumentException.class, () -> FaceMatcher.cosine(new float[0], new float[0]));
    }

    @Test
    void picksTheRightPersonAmongMany() {
        float[] asha = random(1), ben = random(2), cara = random(3);
        List<FaceMatcher.Enrolled> gallery = List.of(
                new FaceMatcher.Enrolled(1, "Asha", asha),
                new FaceMatcher.Enrolled(2, "Ben", ben),
                new FaceMatcher.Enrolled(3, "Cara", cara));

        FaceMatcher.Match m = FaceMatcher.best(noisy(ben, 0.3, 99), gallery);
        assertEquals(2, m.who().userId());
        assertTrue(m.accepted());
        assertTrue(m.similarity() > FaceMatcher.MATCH_THRESHOLD);
    }

    @Test
    void strangerIsNotAccepted() {
        List<FaceMatcher.Enrolled> gallery = List.of(
                new FaceMatcher.Enrolled(1, "Asha", random(1)),
                new FaceMatcher.Enrolled(2, "Ben", random(2)));
        FaceMatcher.Match m = FaceMatcher.best(random(777), gallery);
        assertFalse(m.accepted());
    }

    @Test
    void ambiguousTwinsAreNotAccepted() {
        float[] base = random(5);
        List<FaceMatcher.Enrolled> gallery = List.of(
                new FaceMatcher.Enrolled(1, "Twin A", base),
                new FaceMatcher.Enrolled(2, "Twin B", noisy(base, 0.01, 6)));
        FaceMatcher.Match m = FaceMatcher.best(base, gallery);
        assertFalse(m.accepted(), "two near-identical enrolled faces must not auto-admit");
    }

    @Test
    void emptyGalleryAndLengthMismatch() {
        assertNull(FaceMatcher.best(random(1), List.of()));
        assertNull(FaceMatcher.best(random(1), List.of(new FaceMatcher.Enrolled(1, "X", new float[]{1, 2, 3}))));
    }

    @Test
    void serializationRoundTrip() {
        float[] v = random(42);
        String text = FaceMatcher.serialize(v);
        assertTrue(text.startsWith("SFACE1:"));
        assertArrayEquals(v, FaceMatcher.deserialize(text));
        assertTrue(text.length() < 1000, "must fit comfortably in LONGTEXT");
    }

    @Test
    void deserializeIsStrict() {
        assertNull(FaceMatcher.deserialize(null));
        assertNull(FaceMatcher.deserialize(""));
        assertNull(FaceMatcher.deserialize("OTHER:AAAA"));
        assertNull(FaceMatcher.deserialize("SFACE1:%%%not-base64%%%"));
        assertNull(FaceMatcher.deserialize("SFACE1:AAAAAA=="));
        assertNull(FaceMatcher.deserialize("SFACE1:"));
    }
}
