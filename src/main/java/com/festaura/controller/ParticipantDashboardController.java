package com.festaura.controller;

import com.festaura.model.Registration;
import com.festaura.service.MindService;
import com.festaura.service.RegistrationService;
import com.festaura.service.SchedulePdfService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/** Screen 7: Participant Dashboard (my registrations and "Recommended for You"). */
public class ParticipantDashboardController {

    @FXML private Label welcomeLabel;
    @FXML private Label countLabel;
    @FXML private Label messageLabel;
    @FXML private TableView<Registration> registrationTable;
    @FXML private TableColumn<Registration, String> eventColumn;
    @FXML private TableColumn<Registration, String> categoryColumn;
    @FXML private TableColumn<Registration, String> dateColumn;
    @FXML private TableColumn<Registration, String> venueColumn;
    @FXML private TableColumn<Registration, String> eventStatusColumn;
    @FXML private TableColumn<Registration, String> myStatusColumn;

    @FXML private TableView<MindService.Recommendation> recommendationTable;
    @FXML private TableColumn<MindService.Recommendation, String> recEventColumn;
    @FXML private TableColumn<MindService.Recommendation, String> recCategoryColumn;
    @FXML private TableColumn<MindService.Recommendation, String> recMatchColumn;
    @FXML private Button viewRecButton;

    private final RegistrationService registrationService = new RegistrationService();
    private final MindService mindService = new MindService();

    @FXML
    private void initialize() {
        welcomeLabel.setText("Welcome, " + Session.getCurrentUser().getFullName());
        eventColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEventName()));
        categoryColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getCategoryName())));
        dateColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getSlotDate() == null ? "Not scheduled" : c.getValue().getSlotDate().toString()));
        venueColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getVenueName())));
        eventStatusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEventStatus().getLabel()));
        myStatusColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().isActive() ? "Registered" : "Cancelled"));

        recEventColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().eventName()));
        recCategoryColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));
        recMatchColumn.setCellValueFactory(c -> new SimpleStringProperty(
                Math.round(c.getValue().score() * 100) + "%"));
        recommendationTable.setPlaceholder(new Label("No open events to recommend right now."));
        viewRecButton.disableProperty().bind(recommendationTable.getSelectionModel().selectedItemProperty().isNull());
        FxAsync.run(() -> mindService.recommendFor(Session.getCurrentUser()),
                recs -> recommendationTable.setItems(FXCollections.observableArrayList(recs)),
                ex -> recommendationTable.setPlaceholder(new Label("Recommendations unavailable: " + FxAsync.message(ex))));

        FxAsync.run(() -> registrationService.forParticipant(Session.getCurrentUser()), list -> {
            registrationTable.setItems(FXCollections.observableArrayList(list));
            countLabel.setText(String.valueOf(list.stream().filter(Registration::isActive).count()));
        }, ex -> messageLabel.setText("Could not load registrations: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleViewRecommended() {
        MindService.Recommendation rec = recommendationTable.getSelectionModel().getSelectedItem();
        if (rec == null) return;
        EventDetailController detail = SceneManager.switchSceneWithController(
                "/fxml/event_detail.fxml", "FestAura — " + rec.eventName());
        detail.setEvent(rec.eventId());
    }

    @FXML
    private void handleSchedulePdf() {
        messageLabel.setText("Building your schedule...");
        FxAsync.run(() -> new SchedulePdfService().generateFor(Session.getCurrentUser()), file -> {
            messageLabel.setText("Schedule saved to " + file);
            try {
                if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(file.toFile());
            } catch (Exception | Error e) {
                // saved; opening the viewer is a courtesy
            }
        }, ex -> messageLabel.setText("Could not build the schedule: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleSettings() {
        Navigation.openSettings();
    }

    @FXML
    private void handleTeams() {
        SceneManager.switchScene("/fxml/team_formation.fxml", "FestAura — Find a Team");
    }

    @FXML
    private void handleFeedback() {
        SceneManager.switchScene("/fxml/feedback_form.fxml", "FestAura — Feedback");
    }

    @FXML
    private void handleBrowse() {
        SceneManager.switchScene("/fxml/event_catalog.fxml", "FestAura — Event Catalog");
    }

    @FXML
    private void handlePhoto() {
        SceneManager.switchScene("/fxml/photo_upload.fxml", "FestAura \u2014 My Photo");
    }

    @FXML
    private void handleQrPass() {
        SceneManager.switchScene("/fxml/qr_pass.fxml", "FestAura — My QR Pass");
    }

    @FXML
    private void handleLogout() {
        Navigation.logout();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
