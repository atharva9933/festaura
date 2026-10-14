package com.festaura.vision;

import java.awt.image.BufferedImage;

/** Turns a photo into a face embedding, or says why it can't. Implemented with OpenCV; faked in tests. */
public interface FaceAnalyzer {

    /**
     * @param ok        a single usable face was found (and passed quality checks when strict)
     * @param message   user-facing reason when not ok; a short note when ok
     * @param embedding 128-float face embedding, non-null only when ok
     */
    record Analysis(boolean ok, String message, float[] embedding) {
        public static Analysis reject(String message) {
            return new Analysis(false, message, null);
        }

        public static Analysis accept(float[] embedding) {
            return new Analysis(true, "Photo accepted.", embedding);
        }
    }

    /**
     * @param strict true for registration photos (size, sharpness, frontal checks);
     *               false for live webcam frames, which only need one detectable face
     */
    Analysis analyze(BufferedImage image, boolean strict);
}
