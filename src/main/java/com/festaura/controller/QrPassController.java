package com.festaura.controller;

import com.festaura.model.Registration;
import com.festaura.model.User;
import com.festaura.service.EmailService;
import com.festaura.service.QrPassService;
import com.festaura.service.RegistrationService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import java.io.ByteArrayInputStream;
import java.util.List;

/** Screen 12: QR Entry Pass. */
public class QrPassController {

    private static final int QR_SIZE = 280;

    @FXML private Label nameLabel;
    @FXML private ImageView qrImage;
    @FXML private ListView<String> eventList;
    @FXML private Label messageLabel;
    @FXML private Button emailButton;

    private QrPassService qrPassService;
    private final RegistrationService registrationService = new RegistrationService();
    private final EmailService emailService = new EmailService();

    private byte[] png;

    private record Loaded(byte[] png, List<Registration> registrations) {
    }

    @FXML
    private void initialize() {
        User me = Session.getCurrentUser();
        nameLabel.setText(me.getFullName());
        emailButton.setDisable(true);
        FxAsync.run(() -> {
            qrPassService = new QrPassService();
            byte[] image = qrPassService.png(qrPassService.payloadFor(me), QR_SIZE);
            return new Loaded(image, registrationService.forParticipant(me));
        }, loaded -> {
            png = loaded.png();
            qrImage.setImage(new Image(new ByteArrayInputStream(png)));
            emailButton.setDisable(false);
            List<String> lines = loaded.registrations().stream().filter(Registration::isActive)
                    .map(r -> r.getEventName() + (r.getSlotDate() == null ? "" : "  •  " + r.getSlotDate()))
                    .toList();
            eventList.setItems(FXCollections.observableArrayList(lines));
            if (lines.isEmpty()) eventList.setPlaceholder(new Label("You haven't registered for any events yet."));
        }, ex -> {
            messageLabel.getStyleClass().setAll("error-label");
            messageLabel.setText("Could not build your pass: " + FxAsync.message(ex));
        });
    }

    @FXML
    private void handleEmail() {
        User me = Session.getCurrentUser();
        emailButton.setDisable(true);
        FxAsync.run(() -> emailService.sendEntryPass(me, png), sent -> {
            emailButton.setDisable(false);
            if (sent) {
                messageLabel.getStyleClass().setAll("success-label");
                messageLabel.setText("Pass emailed to " + me.getEmail() + ".");
            } else {
                messageLabel.getStyleClass().setAll("error-label");
                messageLabel.setText(emailService.isConfigured()
                        ? "The email could not be sent. See email_logs for the reason."
                        : "Email isn't set up yet (copy email.properties.example to email.properties).");
            }
        }, ex -> {
            emailButton.setDisable(false);
            messageLabel.getStyleClass().setAll("error-label");
            messageLabel.setText(FxAsync.message(ex));
        });
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }

}
