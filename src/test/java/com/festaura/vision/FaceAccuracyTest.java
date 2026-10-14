package com.festaura.vision;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Measures real-photo accuracy of the shipped pipeline (OpenCvFaceAnalyzer = YuNet detection + quality checks +
 * SFace embedding, then FaceMatcher). Photos live in src/test/resources/faces/me/ (one person) and
 * src/test/resources/faces/other/ (a different person); the folder is git-ignored. Skipped when it is empty.
 * The result is a report (stdout and target/face-accuracy-report.txt); it does not change MATCH_THRESHOLD.
 */
class FaceAccuracyTest {

    private static final Path ROOT = Paths.get("src/test/resources/faces");

    private record Photo(String name, BufferedImage image) {
    }

    record Scored(String name, FaceAnalyzer.Analysis strict, float[] embedding) {
    }

    @Test
    void measureAccuracyOnRealPhotos() throws Exception {
        List<File> meFiles = images(ROOT.resolve("me"));
        List<File> otherFiles = images(ROOT.resolve("other"));
        assumeTrue(meFiles.size() >= 2 && !otherFiles.isEmpty(),
                "need >= 2 photos in faces/me and >= 1 in faces/other (found " + meFiles.size() + " / "
                        + otherFiles.size() + "); accuracy test skipped");

        OpenCvFaceAnalyzer.ensureNativesLoaded();
        OpenCvFaceAnalyzer analyzer = new OpenCvFaceAnalyzer();
        StringBuilder out = new StringBuilder();

        // ---- (a) photo validation with the strict registration checks ---------------------------------------
        out.append("(a) Photo validation (strict, as on the upload screen)\n");
        List<Scored> me = score(analyzer, meFiles, out);
        List<Scored> other = score(analyzer, otherFiles, out);

        // embeddings for matching come from lenient mode (what the gate does), so photos that fail strict
        // validation still contribute data; those are flagged above
        List<Scored> meUsable = me.stream().filter(s -> s.embedding() != null).toList();
        List<Scored> otherUsable = other.stream().filter(s -> s.embedding() != null).toList();
        out.append(String.format(Locale.ROOT, "    usable embeddings: me %d/%d, other %d/%d%n%n",
                meUsable.size(), me.size(), otherUsable.size(), other.size()));
        assumeTrue(meUsable.size() >= 2 && !otherUsable.isEmpty(), "no detectable faces; see report\n" + out);

        out.append(analyse(meUsable, otherUsable));
        System.out.println(out);
        Files.createDirectories(Paths.get("target"));
        Files.writeString(Paths.get("target/face-accuracy-report.txt"), out.toString());
        assertTrue(Files.exists(Paths.get("target/face-accuracy-report.txt")));
    }

    /** Parts (b) to (d) of the report, as a pure function of the embeddings (unit-tested with synthetic data). */
    static String analyse(List<Scored> meUsable, List<Scored> otherUsable) {
        StringBuilder out = new StringBuilder();
        // ---- (b) enrol one .me. photo (first that passes strict validation), match the rest -----------------
        Scored enrolled = meUsable.stream().filter(s -> s.strict().ok()).findFirst().orElse(meUsable.get(0));
        List<FaceMatcher.Enrolled> gallery = List.of(new FaceMatcher.Enrolled(1, "me", enrolled.embedding()));
        List<Scored> genuineProbes = meUsable.stream().filter(s -> s != enrolled).toList();
        out.append("(b) Enrolled: ").append(enrolled.name()).append(" (strict-valid: ").append(enrolled.strict().ok())
                .append("); threshold in use = ").append(FaceMatcher.MATCH_THRESHOLD).append('\n');
        int accepted = 0;
        List<Double> genuine = new ArrayList<>();
        for (Scored s : genuineProbes) {
            FaceMatcher.Match m = FaceMatcher.best(s.embedding(), gallery);
            genuine.add(m.similarity());
            if (m.accepted()) accepted++;
            out.append(String.format(Locale.ROOT, "    me/%-30s similarity %.3f  %s%n", s.name(), m.similarity(),
                    m.accepted() ? "ACCEPTED" : "rejected"));
        }
        out.append(String.format(Locale.ROOT, "    => %d of %d of my other photos accepted%n%n", accepted, genuineProbes.size()));

        // ---- (c) the other person against my enrolment ----------------------------------------------------------
        out.append("(c) Other person vs my enrolment\n");
        int wrong = 0;
        List<Double> impostor = new ArrayList<>();
        for (Scored s : otherUsable) {
            FaceMatcher.Match m = FaceMatcher.best(s.embedding(), gallery);
            impostor.add(m.similarity());
            if (m.accepted()) wrong++;
            out.append(String.format(Locale.ROOT, "    other/%-28s similarity %.3f  %s%n", s.name(), m.similarity(),
                    m.accepted() ? "WRONGLY ACCEPTED" : "rejected"));
        }
        out.append(String.format(Locale.ROOT, "    => %d of %d photos wrongly accepted%n%n", wrong, otherUsable.size()));

        // ---- (d) threshold sweep ------------------------------------------------------------------------------------
        // Extended sets use every pair, so the table has more than one enrolment to learn from.
        List<Double> genuinePairs = new ArrayList<>();
        for (int i = 0; i < meUsable.size(); i++)
            for (int j = i + 1; j < meUsable.size(); j++)
                genuinePairs.add(FaceMatcher.cosine(meUsable.get(i).embedding(), meUsable.get(j).embedding()));
        List<Double> impostorPairs = new ArrayList<>();
        for (Scored a : meUsable)
            for (Scored b : otherUsable) impostorPairs.add(FaceMatcher.cosine(a.embedding(), b.embedding()));

        out.append("(d) Threshold sweep\n");
        out.append(String.format("    %-9s | %-31s | %-35s%n", "threshold", "enrol-one setup (b/c)", "all pairs"));
        out.append(String.format("    %-9s | %-14s %-16s | %-16s %-18s%n", "", "false accepts", "false rejects", "false accepts", "false rejects"));
        for (int step = 0; step <= 8; step++) {
            double t = 0.20 + 0.05 * step;
            long fa = impostor.stream().filter(v -> v >= t - 1e-9).count();
            long fr = genuine.stream().filter(v -> v < t - 1e-9).count();
            long faAll = impostorPairs.stream().filter(v -> v >= t - 1e-9).count();
            long frAll = genuinePairs.stream().filter(v -> v < t - 1e-9).count();
            out.append(String.format(Locale.ROOT, "    %-9.2f | %3d / %-8d %3d / %-10d | %4d / %-9d %4d / %-11d%n", t,
                    fa, impostor.size(), fr, genuine.size(), faAll, impostorPairs.size(), frAll, genuinePairs.size()));
        }

        double maxImpostor = impostorPairs.stream().mapToDouble(Double::doubleValue).max().orElse(Double.NaN);
        double minGenuine = genuinePairs.stream().mapToDouble(Double::doubleValue).min().orElse(Double.NaN);
        double meanGenuine = genuinePairs.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
        out.append(String.format(Locale.ROOT, "%n    all pairs: genuine min %.3f mean %.3f | impostor max %.3f%n",
                minGenuine, meanGenuine, maxImpostor));
        if (minGenuine > maxImpostor) {
            out.append(String.format(Locale.ROOT, "    classes are separable; a threshold between %.3f and %.3f gives 0 errors on this data,"
                    + " midpoint %.3f%n", maxImpostor, minGenuine, (maxImpostor + minGenuine) / 2));
        } else {
            out.append("    genuine and impostor scores overlap on this data: no threshold gives zero errors.\n");
        }
        out.append("    note: small sample, one person each. EXIF-rotated phone photos are NOT auto-rotated by the loader.\n");
        return out.toString();
    }

    private static List<Scored> score(OpenCvFaceAnalyzer analyzer, List<File> files, StringBuilder out) throws IOException {
        List<Scored> list = new ArrayList<>();
        for (File f : files) {
            BufferedImage img = ImageIO.read(f);
            FaceAnalyzer.Analysis strict = analyzer.analyze(img, true);
            float[] emb = strict.ok() ? strict.embedding() : analyzer.analyze(img, false).embedding();
            out.append(String.format("    %-9s %s%s%n", strict.ok() ? "PASS" : "FAIL",
                    f.getParentFile().getName() + "/" + f.getName(), strict.ok() ? "" : "  -> " + strict.message()));
            list.add(new Scored(f.getName(), strict, emb));
        }
        return list;
    }

    private static List<File> images(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(Path::toFile).filter(File::isFile)
                    .filter(f -> f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png|bmp)$"))
                    .sorted().toList();
        }
    }
}
