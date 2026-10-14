package com.festaura.controller;

import com.festaura.model.User;
import com.festaura.service.EmailService;
import com.festaura.service.FaceService;
import com.festaura.service.IdCardService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Registration photo upload with validation and face enrolment (Features 6, 7, 8). */
public class PhotoUploadController {

    @FXML private ImageView previewImage;
    @FXML private Label fileLabel;
    @FXML private Label faceStatusLabel;
    @FXML private Label messageLabel;
    @FXML private Button chooseButton;
    @FXML private Button saveButton;
    @FXML private Button idCardButton;

    private final FaceService faceService = new FaceService();
    private final IdCardService idCardService = new IdCardService();
    private final EmailService emailService = new EmailService();

    private File chosen;

    @FXML
    private void initialize() {
        saveButton.setDisable(true);
        idCardButton.setDisable(true);
        User me = Session.getCurrentUser();
        FxAsync.run(() -> faceService.hasFace(me), has -> {
            faceStatusLabel.setText(has ? "A face photo is on file. Upload a new one to replace it."
                    : "No face photo on file yet. You need one for face-recognition entry.");
            idCardButton.setDisable(false);
        }, ex -> error("Could not check your photo status: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleChoose() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose a clear front-facing photo");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.jpg", "*.jpeg", "*.png"));
        File file = chooser.showOpenDialog(SceneManager.getStage());
        if (file == null) return;
        chosen = file;
        fileLabel.setText(file.getName());
        previewImage.setImage(new Image(file.toURI().toString(), 220, 260, true, true, true));
        saveButton.setDisable(false);
        messageLabel.setText("");
    }

    @FXML
    private void handleSave() {
        if (chosen == null) return;
        User me = Session.getCurrentUser();
        File file = chosen;
        saveButton.setDisable(true);
        chooseButton.setDisable(true);
        info("Checking your photo...");
        FxAsync.run(() -> {
            if (file.length() > FaceService.MAX_PHOTO_BYTES) {
                throw new com.festaura.service.ValidationException("Photo is larger than 10 MB.");
            }
            return faceService.enroll(me, Files.readAllBytes(file.toPath()));
        }, (Path saved) -> {
            chooseButton.setDisable(false);
            idCardButton.setDisable(false);
            faceStatusLabel.setText("Face photo saved. You can now use face-recognition entry.");
            ok("Photo accepted.");
        }, ex -> {
            chooseButton.setDisable(false);
            saveButton.setDisable(false);
            error(FxAsync.message(ex));
        });
    }

    @FXML
    private void handleIdCard() {
        User me = Session.getCurrentUser();
        idCardButton.setDisable(true);
        info("Building your ID card...");
        FxAsync.run(() -> {
            Path file = idCardService.generate(me);
            boolean emailed = emailService.sendIdCard(me, Files.readAllBytes(file));
            return new Object[]{file, emailed};
        }, result -> {
            idCardButton.setDisable(false);
            Path file = (Path) result[0];
            boolean emailed = (boolean) result[1];
            ok("ID card saved to " + file + (emailed ? " and emailed to you."
                    : ". Email was not sent" + (emailService.isConfigured() ? " (see email_logs)." : " (email not set up).")));
        }, ex -> {
            idCardButton.setDisable(false);
            error(FxAsync.message(ex));
        });
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }

    private void ok(String text) {
        messageLabel.getStyleClass().setAll("success-label");
        messageLabel.setText(text);
    }

    private void error(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    private void info(String text) {
        messageLabel.getStyleClass().setAll("muted");
        messageLabel.setText(text);
    }
}
