package com.festaura.vision;

/** Pure geometry / threshold rules for "is this a usable registration photo" (Feature 8). */
public final class FaceQuality {

    /** Shorter image side must be at least this many pixels. */
    public static final int MIN_IMAGE_SIDE = 200;
    /** Detected face box must be at least this wide, in pixels. */
    public static final int MIN_FACE_WIDTH = 80;
    /** Variance of the Laplacian over the face; below this the photo is too blurry. */
    public static final double MIN_SHARPNESS = 60.0;
    /** Maximum eye-line tilt, degrees. */
    public static final double MAX_ROLL_DEGREES = 20.0;
    /** Maximum nose offset from the eye midpoint, as a fraction of eye distance. */
    public static final double MAX_NOSE_OFFSET = 0.30;

    private FaceQuality() {
    }

    /**
     * Front-facing test from YuNet's five landmarks, laid out as
     * [rightEyeX, rightEyeY, leftEyeX, leftEyeY, noseX, noseY, rightMouthX, rightMouthY, leftMouthX, leftMouthY]
     * (the eyes are named from the subject's side, so the "right eye" has the smaller x in the image).
     */
    public static boolean isFrontal(float[] lm) {
        return frontalProblem(lm) == null;
    }

    /** Null when frontal, otherwise what is wrong (for the user message). */
    public static String frontalProblem(float[] lm) {
        if (lm == null || lm.length < 10) return "Could not locate facial landmarks.";
        double dx = lm[2] - lm[0];
        double dy = lm[3] - lm[1];
        double eyeDist = Math.hypot(dx, dy);
        if (eyeDist < 1) return "Could not locate facial landmarks.";
        double roll = Math.toDegrees(Math.atan2(dy, dx));
        if (Math.abs(roll) > MAX_ROLL_DEGREES) return "Head is tilted. Keep your head upright.";
        double midX = (lm[0] + lm[2]) / 2.0;
        double noseOffset = Math.abs(lm[4] - midX) / eyeDist;
        if (noseOffset > MAX_NOSE_OFFSET) return "Face is turned to the side. Look straight at the camera.";
        double midEyeY = (lm[1] + lm[3]) / 2.0;
        double midMouthY = (lm[7] + lm[9]) / 2.0;
        if (lm[5] <= midEyeY || lm[5] >= midMouthY) return "Face is not upright. Look straight at the camera.";
        return null;
    }

    public static boolean isSharp(double laplacianVariance) {
        return laplacianVariance >= MIN_SHARPNESS;
    }
}
