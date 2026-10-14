package com.festaura.service;

import com.festaura.dao.FaceEncodingDAO;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.vision.FaceAnalyzer;
import com.festaura.vision.FaceMatcher;
import com.festaura.vision.OpenCvFaceAnalyzer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** Photo validation + face enrolment at registration (Features 6 and 8) and live recognition at the gate. */
public class FaceService {

    public static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;

    /** What the gate saw: no face, an unknown face, or a match (accepted or not). */
    public record Recognition(boolean faceSeen, FaceMatcher.Match match, String message) {
    }

    private final FaceAnalyzer analyzer;
    private final FaceEncodingDAO faceDAO;
    private final Path photoDir;

    public FaceService() {
        this(new OpenCvFaceAnalyzer(), new FaceEncodingDAO(), defaultPhotoDir());
    }

    public FaceService(FaceAnalyzer analyzer, FaceEncodingDAO faceDAO, Path photoDir) {
        this.analyzer = analyzer;
        this.faceDAO = faceDAO;
        this.photoDir = photoDir;
    }

    public static Path defaultPhotoDir() {
        return Paths.get(System.getProperty("user.home"), ".festaura", "photos");
    }

    /**
     * Validates the uploaded photo (face present, single, sharp, front-facing) and, if it passes,
     * stores the photo and its face encoding for the participant.
     *
     * @return the saved photo path
     * @throws ValidationException with the user-facing reason when the photo is rejected
     */
    public Path enroll(User participant, byte[] imageBytes) {
        if (participant == null || participant.getRole() != Role.PARTICIPANT) {
            throw new ValidationException("Only participants enrol a face photo.");
        }
        if (imageBytes == null || imageBytes.length == 0) throw new ValidationException("Choose a photo first.");
        if (imageBytes.length > MAX_PHOTO_BYTES) throw new ValidationException("Photo is larger than 10 MB.");
        BufferedImage image = decode(imageBytes);
        FaceAnalyzer.Analysis result = analyzer.analyze(image, true);
        if (!result.ok()) throw new ValidationException(result.message());

        Path saved = savePhoto(participant.getUserId(), image);
        faceDAO.save(participant.getUserId(), FaceMatcher.serialize(result.embedding()), saved.toString());
        participant.setPhotoPath(saved.toString());
        return saved;
    }

    public boolean hasFace(User participant) {
        return faceDAO.exists(participant.getUserId());
    }

    /** Enrolled faces of the event's active registrants; load once, then match many frames against it. */
    public List<FaceMatcher.Enrolled> galleryFor(int eventId) {
        return faceDAO.findByEvent(eventId);
    }

    /** Matches one live frame against the gallery. Never throws for "no face" or "no match". */
    public Recognition recognize(BufferedImage frame, List<FaceMatcher.Enrolled> gallery) {
        FaceAnalyzer.Analysis a = analyzer.analyze(frame, false);
        if (!a.ok()) return new Recognition(false, null, a.message());
        FaceMatcher.Match m = FaceMatcher.best(a.embedding(), gallery);
        if (m == null) return new Recognition(true, null, "Nobody registered for this event has a face on file.");
        return new Recognition(true, m, m.accepted() ? "Matched " + m.who().name() : "Face not recognised.");
    }

    private static BufferedImage decode(byte[] bytes) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) throw new ValidationException("That file isn't a readable image (use JPG or PNG).");
            return img;
        } catch (IOException e) {
            throw new ValidationException("That file isn't a readable image (use JPG or PNG).");
        }
    }

    private Path savePhoto(int userId, BufferedImage image) {
        try {
            Files.createDirectories(photoDir);
            Path target = photoDir.resolve("user-" + userId + ".jpg");
            BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = rgb.createGraphics();
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            g.drawImage(image, 0, 0, null);
            g.dispose();
            if (!ImageIO.write(rgb, "jpg", target.toFile())) {
                throw new IOException("no JPEG writer available");
            }
            return target;
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the photo: " + e.getMessage(), e);
        }
    }
}
