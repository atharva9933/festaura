package com.festaura.vision;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the real OpenCV natives and the real YuNet/SFace models, but only on images that contain no face:
 * there is no photo of a real person in the repo, so a positive match is verified by hand at the gate.
 */
class OpenCvFaceAnalyzerTest {

    private static OpenCvFaceAnalyzer analyzer;

    @BeforeAll
    static void load() {
        OpenCvFaceAnalyzer.ensureNativesLoaded();
        analyzer = new OpenCvFaceAnalyzer();
    }

    private static BufferedImage solid(int w, int h, Color c) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(c);
        g.fillRect(0, 0, w, h);
        g.dispose();
        return img;
    }

    private static BufferedImage noise(int w, int h) {
        Random r = new Random(7);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, r.nextInt(0xFFFFFF));
        return img;
    }

    @Test
    void blankPhotoHasNoFace() {
        FaceAnalyzer.Analysis a = analyzer.analyze(solid(400, 400, Color.LIGHT_GRAY), true);
        assertFalse(a.ok());
        assertTrue(a.message().startsWith("No face detected"), a.message());
        assertEquals(null, a.embedding());
    }

    @Test
    void noisePhotoHasNoFace() {
        assertFalse(analyzer.analyze(noise(480, 480), true).ok());
    }

    @Test
    void liveFrameWithoutFaceSaysSo() {
        FaceAnalyzer.Analysis a = analyzer.analyze(solid(640, 480, Color.DARK_GRAY), false);
        assertFalse(a.ok());
        assertEquals("No face in view.", a.message());
    }

    @Test
    void tooSmallPhotoRejectedBeforeAnyDetection() {
        FaceAnalyzer.Analysis a = analyzer.analyze(solid(100, 120, Color.WHITE), true);
        assertFalse(a.ok());
        assertTrue(a.message().startsWith("Image is too small"), a.message());
    }

    @Test
    void nullImageRejected() {
        assertFalse(analyzer.analyze(null, true).ok());
    }

    @Test
    void alphaAndOddImageTypesAreAccepted() {
        BufferedImage argb = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
        BufferedImage gray = new BufferedImage(300, 300, BufferedImage.TYPE_BYTE_GRAY);
        // no face in either, but they must go through conversion without throwing
        assertTrue(analyzer.analyze(argb, true).message().startsWith("No face"));
        assertTrue(analyzer.analyze(gray, true).message().startsWith("No face"));
    }

    @Test
    void hugeImageIsDownscaledNotRejected() {
        FaceAnalyzer.Analysis a = analyzer.analyze(solid(3000, 2000, Color.GRAY), true);
        assertTrue(a.message().startsWith("No face"), a.message());
    }

    @Test
    void sharpnessSeparatesCrispFromBlurry() {
        Mat crisp = OpenCvFaceAnalyzer.toBgr(noise(200, 200));
        Mat gray = new Mat();
        Imgproc.cvtColor(crisp, gray, Imgproc.COLOR_BGR2GRAY);
        double crispScore = OpenCvFaceAnalyzer.sharpness(gray);

        Mat blurred = new Mat();
        Imgproc.GaussianBlur(gray, blurred, new Size(31, 31), 12);
        double blurScore = OpenCvFaceAnalyzer.sharpness(blurred);

        Mat flat = new Mat(100, 100, CvType.CV_8UC1);
        flat.setTo(new org.opencv.core.Scalar(128));
        double flatScore = OpenCvFaceAnalyzer.sharpness(flat);

        assertTrue(FaceQuality.isSharp(crispScore), "noise should count as sharp: " + crispScore);
        assertFalse(FaceQuality.isSharp(blurScore), "heavy blur should fail: " + blurScore);
        assertFalse(FaceQuality.isSharp(flatScore));
        assertTrue(crispScore > blurScore * 10);
    }

    @Test
    void bgrConversionKeepsColourOrder() {
        Mat m = OpenCvFaceAnalyzer.toBgr(solid(10, 10, new Color(255, 0, 0))); // pure red
        double[] px = m.get(5, 5);
        assertEquals(0, px[0], 1); // B
        assertEquals(0, px[1], 1); // G
        assertEquals(255, px[2], 1); // R
    }
}
