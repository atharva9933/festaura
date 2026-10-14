package com.festaura.controller;

import com.festaura.dao.EntryLogDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.User;
import com.festaura.service.EventService;
import com.festaura.service.FaceService;
import com.festaura.service.GateService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import com.festaura.vision.FaceMatcher;
import com.github.sarxos.webcam.Webcam;
import com.github.sarxos.webcam.WebcamResolution;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Screen 13: Face Recognition Entry Gate. The webcam preview runs on its own thread; recognition
 * runs on another so a slow match never freezes the picture or the UI.
 */
public class FaceGateController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final long RECOGNISE_EVERY_MS = 1200;
    private static final long SAME_FACE_COOLDOWN_MS = 5000;

    @FXML private ComboBox<Event> eventCombo;
    @FXML private Button cameraButton;
    @FXML private ImageView cameraView;
    @FXML private Label resultLabel;
    @FXML private Label galleryLabel;
    @FXML private TableView<EntryLogDAO.Row> logTable;
    @FXML private TableColumn<EntryLogDAO.Row, String> timeColumn;
    @FXML private TableColumn<EntryLogDAO.Row, String> nameColumn;
    @FXML private TableColumn<EntryLogDAO.Row, String> resultColumn;
    @FXML private TableColumn<EntryLogDAO.Row, String> reasonColumn;

    private final EventService eventService = new EventService();
    private final FaceService faceService = new FaceService();
    private final GateService gateService = new GateService();

    private volatile boolean running;
    private volatile Webcam webcam;
    /** Selected event, mirrored from the combo box so the matcher thread never touches a UI control. */
    private volatile Event selectedEvent;
    /** The open camera, if any, so App.stop() can release it when the window is closed. */
    private static volatile Webcam activeCamera;
    private volatile BufferedImage latestFrame;
    private volatile List<FaceMatcher.Enrolled> gallery = List.of();
    private final AtomicBoolean framePending = new AtomicBoolean();
    private final AtomicBoolean recognising = new AtomicBoolean();
    private int lastUserId = -1;
    private long lastActionAt;

    @FXML
    private void initialize() {
        timeColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().time() == null ? "" : c.getValue().time().format(TIME)));
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().participantName()));
        resultColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().result()));
        reasonColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().reason() == null ? "" : c.getValue().reason()));

        cameraButton.setDisable(true);
        eventCombo.valueProperty().addListener((obs, old, ev) -> onEventChosen(ev));
        FxAsync.run(() -> eventService.eventsWithStatus(EventStatus.REG_CLOSED, EventStatus.ONGOING),
                (List<Event> events) -> {
                    eventCombo.setItems(FXCollections.observableArrayList(events));
                    if (events.isEmpty()) {
                        show(false, "No event is open for entry yet (status must be Registration Closed or Ongoing).");
                    } else {
                        eventCombo.getSelectionModel().selectFirst();
                    }
                }, ex -> show(false, "Could not load events: " + FxAsync.message(ex)));
    }

    private void onEventChosen(Event ev) {
        selectedEvent = ev;
        cameraButton.setDisable(ev == null);
        gallery = List.of();
        if (ev == null) return;
        galleryLabel.setText("Loading faces...");
        FxAsync.run(() -> faceService.galleryFor(ev.getEventId()), faces -> {
            gallery = faces;
            galleryLabel.setText(faces.size() + " registered participant(s) have a face on file.");
        }, ex -> galleryLabel.setText("Could not load faces: " + FxAsync.message(ex)));
        refreshLog();
    }

    @FXML
    private void handleCamera() {
        if (running) {
            stopCamera();
            cameraButton.setText("Start camera");
            show(false, "Camera stopped.");
        } else {
            startCamera();
        }
    }

    private void startCamera() {
        cameraButton.setDisable(true);
        show(false, "Starting camera...");
        FxAsync.run(() -> {
            Webcam cam = Webcam.getDefault();
            if (cam == null) throw new IllegalStateException("No webcam found. Plug one in and try again.");
            cam.setViewSize(WebcamResolution.VGA.getSize());
            if (!cam.open()) throw new IllegalStateException("The webcam could not be opened (is another app using it?).");
            return cam;
        }, cam -> {
            webcam = cam;
            activeCamera = cam;
            running = true;
            cameraButton.setDisable(false);
            cameraButton.setText("Stop camera");
            show(false, "Waiting for a face...");
            startThreads(cam);
        }, ex -> {
            cameraButton.setDisable(false);
            show(false, FxAsync.message(ex));
        });
    }

    private void startThreads(Webcam cam) {
        Thread preview = new Thread(() -> {
            while (running) {
                try {
                    BufferedImage img = cam.getImage();
                    if (img != null) {
                        latestFrame = img;
                        if (framePending.compareAndSet(false, true)) {
                            WritableImage fx = toFx(img);
                            Platform.runLater(() -> {
                                cameraView.setImage(fx);
                                framePending.set(false);
                            });
                        }
                    }
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    return;
                } catch (RuntimeException e) {
                    framePending.set(false);
                }
            }
        }, "festaura-camera-preview");
        preview.setDaemon(true);
        preview.start();

        Thread matcher = new Thread(() -> {
            while (running) {
                try {
                    Thread.sleep(RECOGNISE_EVERY_MS);
                    BufferedImage frame = latestFrame;
                    Event ev = selectedEvent;
                    if (frame != null && ev != null && recognising.compareAndSet(false, true)) {
                        try {
                            recogniseOnce(frame, ev);
                        } finally {
                            recognising.set(false);
                        }
                    }
                } catch (InterruptedException e) {
                    return;
                } catch (RuntimeException e) {
                    String msg = FxAsync.message(e);
                    Platform.runLater(() -> show(false, "Recognition error: " + msg));
                }
            }
        }, "festaura-face-matcher");
        matcher.setDaemon(true);
        matcher.start();
    }

    /** Runs on the matcher thread. */
    private void recogniseOnce(BufferedImage frame, Event ev) {
        FaceService.Recognition r = faceService.recognize(frame, gallery);
        long now = System.currentTimeMillis();
        if (!r.faceSeen()) {
            Platform.runLater(() -> show(false, "Waiting for a face..."));
            return;
        }
        FaceMatcher.Match m = r.match();
        if (m == null || !m.accepted()) {
            if (now - lastActionAt < 2000) return;
            lastActionAt = now;
            lastUserId = -1;
            String text = "UNMATCHED FACE - verify this person's ID manually.";
            Platform.runLater(() -> show(false, text));
            return;
        }
        int userId = m.who().userId();
        if (userId == lastUserId && now - lastActionAt < SAME_FACE_COOLDOWN_MS) return;
        lastUserId = userId;
        lastActionAt = now;
        User volunteer = Session.getCurrentUser();
        GateService.ScanResult result = gateService.admitByFace(volunteer, ev.getEventId(), userId);
        Platform.runLater(() -> {
            show(result.granted(), result.message());
            refreshLog();
        });
    }

    private void refreshLog() {
        Event ev = eventCombo.getValue();
        if (ev == null) return;
        FxAsync.run(() -> gateService.recent(ev.getEventId()),
                rows -> logTable.setItems(FXCollections.observableArrayList(rows)),
                ex -> show(false, FxAsync.message(ex)));
    }

    private void stopCamera() {
        running = false;
        Webcam cam = webcam;
        webcam = null;
        activeCamera = null;
        latestFrame = null;
        if (cam != null) {
            FxAsync.run(() -> {
                cam.close();
                return null;
            }, v -> { }, null);
        }
        cameraView.setImage(null);
    }

    /** Closes the webcam if the app is shutting down while the gate screen is open. */
    public static void shutdownCamera() {
        Webcam cam = activeCamera;
        activeCamera = null;
        if (cam != null) cam.close();
    }

    @FXML
    private void handleBack() {
        stopCamera();
        Navigation.goHome();
    }

    private void show(boolean ok, String text) {
        resultLabel.getStyleClass().setAll(ok ? "gate-ok" : "gate-denied");
        resultLabel.setText(text);
    }

    /** BufferedImage to JavaFX image without needing the javafx-swing module. */
    private static WritableImage toFx(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        WritableImage out = new WritableImage(w, h);
        out.getPixelWriter().setPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), argb, 0, w);
        return out;
    }
}
