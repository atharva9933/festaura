package com.festaura.controller;

import com.festaura.dao.FeedbackDAO;
import com.festaura.service.FeedbackService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;

/** Participants rate events they attended or registered for. */
public class FeedbackFormController {

    private static final String[] STARS = {"5 - Excellent", "4 - Good", "3 - Okay", "2 - Poor", "1 - Terrible"};

    @FXML private ComboBox<FeedbackDAO.Reviewable> eventCombo;
    @FXML private ComboBox<String> ratingCombo;
    @FXML private TextArea commentArea;
    @FXML private Button submitButton;
    @FXML private Label messageLabel;

    private final FeedbackService feedbackService = new FeedbackService();

    @FXML
    private void initialize() {
        ratingCombo.setItems(FXCollections.observableArrayList(STARS));
        ratingCombo.getSelectionModel().selectFirst();
        loadEvents();
    }

    private void loadEvents() {
        FxAsync.run(() -> feedbackService.reviewable(Session.getCurrentUser()), events -> {
            eventCombo.setItems(FXCollections.observableArrayList(events));
            if (events.isEmpty()) info("Nothing to review right now.");
        }, ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleSubmit() {
        FeedbackDAO.Reviewable ev = eventCombo.getValue();
        if (ev == null) {
            fail("Choose an event first.");
            return;
        }
        int rating = 5 - ratingCombo.getSelectionModel().getSelectedIndex();
        String comment = commentArea.getText();
        submitButton.setDisable(true);
        FxAsync.run(() -> {
            feedbackService.submit(Session.getCurrentUser(), ev.eventId(), rating, comment);
            return null;
        }, done -> {
            submitButton.setDisable(false);
            commentArea.clear();
            ok("Thanks! Feedback for " + ev.name() + " saved.");
            loadEvents();
        }, ex -> {
            submitButton.setDisable(false);
            fail(FxAsync.message(ex));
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

    private void info(String text) {
        messageLabel.getStyleClass().setAll("muted");
        messageLabel.setText(text);
    }

    private void fail(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }
}
