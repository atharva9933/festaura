package com.festaura.controller;

import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.service.EmailService;
import com.festaura.service.EventService;
import com.festaura.service.RegistrationService;
import com.festaura.util.FxAsync;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

/** Screen 9: Event Detail + Registration. */
public class EventDetailController {

    @FXML private Label nameLabel;
    @FXML private Label statusLabel;
    @FXML private Label categoryLabel;
    @FXML private Label whenLabel;
    @FXML private Label venueLabel;
    @FXML private Label typeLabel;
    @FXML private Label feeLabel;
    @FXML private Label seatsLabel;
    @FXML private Label descriptionLabel;
    @FXML private Label messageLabel;
    @FXML private Button registerButton;
    @FXML private Button cancelButton;

    private final EventService eventService = new EventService();
    private final RegistrationService registrationService = new RegistrationService();
    private final EmailService emailService = new EmailService();

    private int eventId;
    private Event event;

    private record Loaded(Event event, boolean registered) {
    }

    public void setEvent(int eventId) {
        this.eventId = eventId;
        refresh();
    }

    private void refresh() {
        User user = Session.getCurrentUser();
        registerButton.setDisable(true);
        cancelButton.setDisable(true);
        FxAsync.run(() -> new Loaded(eventService.findById(eventId), registrationService.isRegistered(user, eventId)),
                loaded -> show(loaded.event(), loaded.registered()),
                ex -> showError(FxAsync.message(ex)));
    }

    private void show(Event e, boolean registered) {
        if (e == null) {
            showError("This event no longer exists.");
            return;
        }
        this.event = e;
        nameLabel.setText(e.getName());
        statusLabel.setText(e.getStatus().getLabel());
        categoryLabel.setText(e.getCategoryName() == null ? "-" : e.getCategoryName());
        whenLabel.setText(EventCatalogController.when(e));
        venueLabel.setText(e.getVenueName() == null ? "-" : e.getVenueName());
        typeLabel.setText(EventCatalogController.teamLabel(e));
        feeLabel.setText(EventCatalogController.fee(e));
        seatsLabel.setText(e.getRegisteredCount() + " registered of " + e.getMaxParticipants()
                + " (" + e.getSeatsLeft() + " left)");
        descriptionLabel.setText(e.getDescription() == null || e.getDescription().isBlank()
                ? "No description." : e.getDescription());

        boolean participant = Session.getCurrentUser().getRole() == Role.PARTICIPANT;
        boolean open = e.getStatus() == EventStatus.REG_OPEN;
        registerButton.setDisable(!participant || !open || registered || e.getSeatsLeft() == 0);
        registerButton.setText(registered ? "Registered ✓" : "Register");
        cancelButton.setDisable(!participant || !open || !registered);
        if (participant && !open && !registered) {
            messageLabel.getStyleClass().setAll("error-label");
            messageLabel.setText("Registration is not open for this event.");
        }
    }

    private void showError(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    @FXML
    private void handleRegister() {
        User user = Session.getCurrentUser();
        registerButton.setDisable(true);
        FxAsync.run(() -> {
            registrationService.register(user, event);
            return null;
        }, v -> {
            messageLabel.getStyleClass().setAll("success-label");
            messageLabel.setText("You are registered for " + event.getName() + ".");
            refresh();
            Event registeredFor = event;
            FxAsync.run(() -> emailService.sendRegistrationConfirmation(user, registeredFor), sent -> { }, null);
        }, ex -> {
            showError(FxAsync.message(ex));
            refresh();
        });
    }

    @FXML
    private void handleCancelRegistration() {
        User user = Session.getCurrentUser();
        cancelButton.setDisable(true);
        FxAsync.run(() -> {
            registrationService.cancel(user, event);
            return null;
        }, v -> {
            messageLabel.getStyleClass().setAll("success-label");
            messageLabel.setText("Registration cancelled.");
            refresh();
        }, ex -> {
            showError(FxAsync.message(ex));
            refresh();
        });
    }

    @FXML
    private void handleBack() {
        SceneManager.switchScene("/fxml/event_catalog.fxml", "FestAura — Event Catalog");
    }
}
