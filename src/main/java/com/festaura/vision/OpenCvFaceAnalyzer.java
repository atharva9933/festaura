package com.festaura.vision;

import nu.pattern.OpenCV;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfDouble;
import org.opencv.core.Rect;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;
import org.opencv.objdetect.FaceDetectorYN;
import org.opencv.objdetect.FaceRecognizerSF;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** YuNet detector + SFace recognizer from OpenCV's own model zoo (files in resources/vision). */
public class OpenCvFaceAnalyzer implements FaceAnalyzer {

    private static final String DETECTOR_MODEL = "face_detection_yunet_2023mar.onnx";
    private static final String RECOGNIZER_MODEL = "face_recognition_sface_2021dec.onnx";
    private static final int MAX_SIDE = 1280;

    private static boolean nativesLoaded;

    private FaceDetectorYN detector;
    private FaceRecognizerSF recognizer;

    /** Loads the OpenCV native library once per JVM (org.openpnp bundles it; no manual DLL needed). */
    public static synchronized void ensureNativesLoaded() {
        if (!nativesLoaded) {
            OpenCV.loadLocally();
            nativesLoaded = true;
        }
    }

    private synchronized void init() {
        if (detector != null) return;
        ensureNativesLoaded();
        try {
            Path dir = Files.createTempDirectory("festaura-models");
            dir.toFile().deleteOnExit();
            String det = extract(dir, DETECTOR_MODEL);
            String rec = extract(dir, RECOGNIZER_MODEL);
            detector = FaceDetectorYN.create(det, "", new Size(320, 320), 0.8f, 0.3f, 5000);
            recognizer = FaceRecognizerSF.create(rec, "");
        } catch (IOException e) {
            throw new IllegalStateException("Could not load face models: " + e.getMessage(), e);
        }
    }

    private static String extract(Path dir, String name) throws IOException {
        try (InputStream in = OpenCvFaceAnalyzer.class.getResourceAsStream("/vision/" + name)) {
            if (in == null) throw new IOException("Missing model resource /vision/" + name);
            Path target = dir.resolve(name);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().deleteOnExit();
            return target.toString();
        }
    }

    @Override
    public synchronized Analysis analyze(BufferedImage image, boolean strict) {
        if (image == null) return Analysis.reject("That file isn't a readable image (use JPG or PNG).");
        int shortSide = Math.min(image.getWidth(), image.getHeight());
        if (strict && shortSide < FaceQuality.MIN_IMAGE_SIDE) {
            return Analysis.reject("Image is too small. Use a photo at least "
                    + FaceQuality.MIN_IMAGE_SIDE + " pixels on its shorter side.");
        }
        init();
        Mat bgr = toBgr(image);
        Mat faces = new Mat();
        Mat aligned = new Mat();
        Mat feature = new Mat();
        try {
            detector.setInputSize(new Size(bgr.cols(), bgr.rows()));
            detector.detect(bgr, faces);
            int count = faces.rows();
            if (count == 0) {
                return Analysis.reject(strict
                        ? "No face detected. Please upload a clear front-facing photo."
                        : "No face in view.");
            }
            if (strict && count > 1) {
                return Analysis.reject("More than one face detected. Upload a photo with only you in it.");
            }
            int pick = largestFace(faces);
            float[] row = new float[15];
            faces.get(pick, 0, row);

            if (strict) {
                String problem = strictProblem(bgr, row);
                if (problem != null) return Analysis.reject(problem);
            }

            recognizer.alignCrop(bgr, faces.row(pick), aligned);
            recognizer.feature(aligned, feature);
            float[] embedding = new float[FaceMatcher.EMBEDDING_SIZE];
            if (feature.total() != embedding.length) {
                return Analysis.reject("Face model returned an unexpected result.");
            }
            feature.get(0, 0, embedding);
            return Analysis.accept(embedding);
        } finally {
            bgr.release();
            faces.release();
            aligned.release();
            feature.release();
        }
    }

    private static String strictProblem(Mat bgr, float[] row) {
        if (row[2] < FaceQuality.MIN_FACE_WIDTH) {
            return "Your face is too small in the photo. Move closer or crop the image.";
        }
        String frontal = FaceQuality.frontalProblem(java.util.Arrays.copyOfRange(row, 4, 14));
        if (frontal != null) return "Please upload a clear front-facing photo. " + frontal;
        Rect box = clamp(new Rect((int) row[0], (int) row[1], (int) row[2], (int) row[3]), bgr.cols(), bgr.rows());
        if (box.width < 10 || box.height < 10) return "Face is cut off at the edge of the photo.";
        Mat gray = new Mat();
        try (AutoMat face = new AutoMat(bgr.submat(box))) {
            Imgproc.cvtColor(face.mat, gray, Imgproc.COLOR_BGR2GRAY);
            if (!FaceQuality.isSharp(sharpness(gray))) {
                return "The photo is too blurry. Please upload a sharper photo.";
            }
        } finally {
            gray.release();
        }
        return null;
    }

    /** Variance of the Laplacian: high for crisp detail, low for blur or flat images. */
    static double sharpness(Mat gray) {
        Mat lap = new Mat();
        MatOfDouble mean = new MatOfDouble();
        MatOfDouble std = new MatOfDouble();
        try {
            Imgproc.Laplacian(gray, lap, CvType.CV_64F);
            Core.meanStdDev(lap, mean, std);
            double s = std.get(0, 0)[0];
            return s * s;
        } finally {
            lap.release();
            mean.release();
            std.release();
        }
    }

    private static int largestFace(Mat faces) {
        int best = 0;
        double bestArea = -1;
        for (int i = 0; i < faces.rows(); i++) {
            double area = faces.get(i, 2)[0] * faces.get(i, 3)[0];
            if (area > bestArea) {
                bestArea = area;
                best = i;
            }
        }
        return best;
    }

    private static Rect clamp(Rect r, int w, int h) {
        int x = Math.max(0, r.x), y = Math.max(0, r.y);
        int x2 = Math.min(w, r.x + r.width), y2 = Math.min(h, r.y + r.height);
        return new Rect(x, y, Math.max(0, x2 - x), Math.max(0, y2 - y));
    }

    /** BufferedImage (any type, with or without alpha) to a BGR Mat, downscaled if huge. */
    static Mat toBgr(BufferedImage src) {
        BufferedImage bgr = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = bgr.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, bgr.getWidth(), bgr.getHeight());
        g.drawImage(src, 0, 0, null);
        g.dispose();
        byte[] data = ((DataBufferByte) bgr.getRaster().getDataBuffer()).getData();
        Mat mat = new Mat(bgr.getHeight(), bgr.getWidth(), CvType.CV_8UC3);
        mat.put(0, 0, data);
        int longSide = Math.max(mat.cols(), mat.rows());
        if (longSide > MAX_SIDE) {
            double scale = (double) MAX_SIDE / longSide;
            Mat small = new Mat();
            Imgproc.resize(mat, small, new Size(Math.round(mat.cols() * scale), Math.round(mat.rows() * scale)),
                    0, 0, Imgproc.INTER_AREA);
            mat.release();
            return small;
        }
        return mat;
    }

    private static final class AutoMat implements AutoCloseable {
        final Mat mat;

        AutoMat(Mat mat) {
            this.mat = mat;
        }

        @Override
        public void close() {
            mat.release();
        }
    }
}
