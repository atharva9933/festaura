package com.festaura.controller;

import com.festaura.model.Registration;
import com.festaura.service.RegistrationService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/** Screen 7: Participant Dashboard (my registrations; recommendations arrive with the Mind layer). */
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

    private final RegistrationService registrationService = new RegistrationService();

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

        FxAsync.run(() -> registrationService.forParticipant(Session.getCurrentUser()), list -> {
            registrationTable.setItems(FXCollections.observableArrayList(list));
            countLabel.setText(String.valueOf(list.stream().filter(Registration::isActive).count()));
        }, ex -> messageLabel.setText("Could not load registrations: " + FxAsync.message(ex)));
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
