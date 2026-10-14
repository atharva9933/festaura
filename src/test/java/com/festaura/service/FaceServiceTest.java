package com.festaura.service;

import com.festaura.dao.FaceEncodingDAO;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.vision.FaceAnalyzer;
import com.festaura.vision.FaceMatcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaceServiceTest {

    static class FakeAnalyzer implements FaceAnalyzer {
        Analysis next = Analysis.reject("no");
        boolean lastStrict;
        int calls;

        @Override
        public Analysis analyze(BufferedImage image, boolean strict) {
            calls++;
            lastStrict = strict;
            return next;
        }
    }

    record Saved(int userId, String data, String path) {
    }

    static class FakeFaceDAO extends FaceEncodingDAO {
        final List<Saved> saved = new ArrayList<>();
        List<FaceMatcher.Enrolled> gallery = List.of();

        @Override
        public void save(int userId, String encodingData, String photoPath) {
            saved.add(new Saved(userId, encodingData, photoPath));
        }

        @Override
        public boolean exists(int userId) {
            return saved.stream().anyMatch(s -> s.userId() == userId);
        }

        @Override
        public List<FaceMatcher.Enrolled> findByEvent(int eventId) {
            return gallery;
        }
    }

    @TempDir
    Path dir;

    private final FakeAnalyzer analyzer = new FakeAnalyzer();
    private final FakeFaceDAO dao = new FakeFaceDAO();

    private FaceService service() {
        return new FaceService(analyzer, dao, dir);
    }

    private static User participant(int id) {
        User u = new User();
        u.setUserId(id);
        u.setRole(Role.PARTICIPANT);
        return u;
    }

    private static byte[] png(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static float[] embedding(long seed) {
        Random r = new Random(seed);
        float[] v = new float[FaceMatcher.EMBEDDING_SIZE];
        for (int i = 0; i < v.length; i++) v[i] = (float) r.nextGaussian();
        return v;
    }

    @Test
    void acceptedPhotoIsSavedWithEncoding() throws Exception {
        float[] emb = embedding(1);
        analyzer.next = FaceAnalyzer.Analysis.accept(emb);
        User u = participant(7);

        Path saved = service().enroll(u, png(300, 300));

        assertTrue(analyzer.lastStrict, "registration photos get the strict checks");
        assertTrue(Files.exists(saved));
        assertEquals("user-7.jpg", saved.getFileName().toString());
        assertNotNull(ImageIO.read(saved.toFile()), "stored file must be a readable image");
        assertEquals(1, dao.saved.size());
        assertEquals(7, dao.saved.get(0).userId());
        assertEquals(saved.toString(), dao.saved.get(0).path());
        assertEquals(emb.length, FaceMatcher.deserialize(dao.saved.get(0).data()).length);
        assertEquals(saved.toString(), u.getPhotoPath());
        assertTrue(service().hasFace(u));
    }

    @Test
    void rejectedPhotoIsNotStoredAndMessageReachesUser() throws Exception {
        analyzer.next = FaceAnalyzer.Analysis.reject("The photo is too blurry. Please upload a sharper photo.");
        ValidationException ex = assertThrows(ValidationException.class,
                () -> service().enroll(participant(7), png(300, 300)));
        assertEquals("The photo is too blurry. Please upload a sharper photo.", ex.getMessage());
        assertTrue(dao.saved.isEmpty());
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void badInputsAreRefusedBeforeAnalysis() throws Exception {
        FaceService svc = service();
        assertThrows(ValidationException.class, () -> svc.enroll(null, png(10, 10)));
        User admin = participant(1);
        admin.setRole(Role.SUPER_ADMIN);
        assertThrows(ValidationException.class, () -> svc.enroll(admin, png(10, 10)));
        assertThrows(ValidationException.class, () -> svc.enroll(participant(1), null));
        assertThrows(ValidationException.class, () -> svc.enroll(participant(1), new byte[0]));
        assertThrows(ValidationException.class, () -> svc.enroll(participant(1), "not an image".getBytes()));
        assertThrows(ValidationException.class,
                () -> svc.enroll(participant(1), new byte[(int) FaceService.MAX_PHOTO_BYTES + 1]));
        assertEquals(0, analyzer.calls);
    }

    @Test
    void reEnrollingReplacesThePhotoFile() throws Exception {
        analyzer.next = FaceAnalyzer.Analysis.accept(embedding(1));
        service().enroll(participant(7), png(300, 300));
        analyzer.next = FaceAnalyzer.Analysis.accept(embedding(2));
        service().enroll(participant(7), png(320, 320));
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
        assertEquals(2, dao.saved.size());
    }

    // ---------- recognition ----------

    @Test
    void recognisesEnrolledFace() throws Exception {
        float[] ben = embedding(2);
        List<FaceMatcher.Enrolled> gallery = List.of(
                new FaceMatcher.Enrolled(1, "Asha", embedding(1)),
                new FaceMatcher.Enrolled(2, "Ben", ben));
        analyzer.next = FaceAnalyzer.Analysis.accept(ben.clone());

        FaceService.Recognition r = service().recognize(new BufferedImage(10, 10, 1), gallery);

        assertFalse(analyzer.lastStrict, "live frames use the lenient mode");
        assertTrue(r.faceSeen());
        assertTrue(r.match().accepted());
        assertEquals(2, r.match().who().userId());
        assertEquals("Matched Ben", r.message());
    }

    @Test
    void unknownFaceIsSeenButNotAccepted() {
        analyzer.next = FaceAnalyzer.Analysis.accept(embedding(999));
        FaceService.Recognition r = service().recognize(new BufferedImage(10, 10, 1),
                List.of(new FaceMatcher.Enrolled(1, "Asha", embedding(1))));
        assertTrue(r.faceSeen());
        assertFalse(r.match().accepted());
        assertEquals("Face not recognised.", r.message());
    }

    @Test
    void noFaceInFrame() {
        analyzer.next = FaceAnalyzer.Analysis.reject("No face in view.");
        FaceService.Recognition r = service().recognize(new BufferedImage(10, 10, 1), List.of());
        assertFalse(r.faceSeen());
        assertNull(r.match());
    }

    @Test
    void emptyGalleryIsReportedNotCrashed() {
        analyzer.next = FaceAnalyzer.Analysis.accept(embedding(1));
        FaceService.Recognition r = service().recognize(new BufferedImage(10, 10, 1), List.of());
        assertTrue(r.faceSeen());
        assertNull(r.match());
        assertTrue(r.message().contains("face on file"));
    }
}
