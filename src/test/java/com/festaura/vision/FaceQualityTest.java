package com.festaura.vision;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaceQualityTest {

    /** Landmarks of a frontal 100px-wide face: eyes level, nose centred, mouth below. */
    private static float[] frontal() {
        return new float[]{30, 40, 70, 40, 50, 60, 35, 80, 65, 80};
    }

    @Test
    void frontalFacePasses() {
        assertTrue(FaceQuality.isFrontal(frontal()));
        assertNull(FaceQuality.frontalProblem(frontal()));
    }

    @Test
    void tiltedHeadFails() {
        float[] lm = frontal();
        lm[3] = 70; // left eye far lower than right eye: ~37 degrees
        assertNotNull(FaceQuality.frontalProblem(lm));
        assertTrue(FaceQuality.frontalProblem(lm).contains("tilted"));
    }

    @Test
    void turnedHeadFails() {
        float[] lm = frontal();
        lm[4] = 68; // nose pulled toward one eye
        String problem = FaceQuality.frontalProblem(lm);
        assertNotNull(problem);
        assertTrue(problem.contains("turned"));
    }

    @Test
    void slightTurnIsTolerated() {
        float[] lm = frontal();
        lm[4] = 56; // nose off-centre by 6px of 40px eye distance = 0.15
        assertTrue(FaceQuality.isFrontal(lm));
    }

    @Test
    void impossibleGeometryFails() {
        float[] lm = frontal();
        lm[5] = 30; // nose above the eyes
        assertFalse(FaceQuality.isFrontal(lm));
        lm = frontal();
        lm[5] = 90; // nose below the mouth
        assertFalse(FaceQuality.isFrontal(lm));
    }

    @Test
    void missingOrDegenerateLandmarksFail() {
        assertFalse(FaceQuality.isFrontal(null));
        assertFalse(FaceQuality.isFrontal(new float[5]));
        assertFalse(FaceQuality.isFrontal(new float[10])); // both eyes at the same point
    }

    @Test
    void sharpnessThreshold() {
        assertTrue(FaceQuality.isSharp(FaceQuality.MIN_SHARPNESS));
        assertTrue(FaceQuality.isSharp(500));
        assertFalse(FaceQuality.isSharp(FaceQuality.MIN_SHARPNESS - 0.1));
    }
}
