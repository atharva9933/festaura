package com.festaura.controller;

import com.festaura.model.College;
import com.festaura.service.CollegeService;
import com.festaura.service.DashboardService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.PropertyValueFactory;

import java.util.List;

public class SuperAdminDashboardController {

    @FXML private Label welcomeLabel;
    @FXML private Label collegeCountLabel;
    @FXML private Label participantCountLabel;
    @FXML private Label eventCountLabel;
    @FXML private Label registrationCountLabel;
    @FXML private Label errorLabel;
    @FXML private TableView<College> collegeTable;
    @FXML private TableColumn<College, String> nameColumn;
    @FXML private TableColumn<College, String> cityColumn;
    @FXML private TableColumn<College, String> affiliationColumn;
    @FXML private TableColumn<College, String> contactColumn;
    @FXML private TableColumn<College, Integer> maxParticipantsColumn;

    private final CollegeService collegeService = new CollegeService();
    private final DashboardService dashboardService = new DashboardService();

    private record Data(List<College> colleges, DashboardService.Summary summary) {
    }

    @FXML
    private void initialize() {
        if (Session.getCurrentUser() != null) {
            welcomeLabel.setText("Welcome, " + Session.getCurrentUser().getFullName());
        }

        nameColumn.setCellValueFactory(new PropertyValueFactory<>("collegeName"));
        cityColumn.setCellValueFactory(new PropertyValueFactory<>("city"));
        affiliationColumn.setCellValueFactory(new PropertyValueFactory<>("affiliation"));
        contactColumn.setCellValueFactory(new PropertyValueFactory<>("coordinatorContact"));
        maxParticipantsColumn.setCellValueFactory(new PropertyValueFactory<>("maxParticipantsPerEvent"));

        FxAsync.run(() -> new Data(collegeService.findAll(), dashboardService.summary()), data -> {
            collegeTable.setItems(FXCollections.observableArrayList(data.colleges()));
            collegeCountLabel.setText(String.valueOf(data.summary().colleges()));
            participantCountLabel.setText(String.valueOf(data.summary().participants()));
            eventCountLabel.setText(String.valueOf(data.summary().events()));
            registrationCountLabel.setText(String.valueOf(data.summary().registrations()));
        }, ex -> errorLabel.setText("Could not load dashboard: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleAddCollege() {
        SceneManager.switchScene("/fxml/college_registration.fxml", "FestAura — Register College");
    }

    @FXML
    private void handleCreateUser() {
        SceneManager.switchScene("/fxml/create_user.fxml", "FestAura — Create Account");
    }

    @FXML
    private void handleManageEvents() {
        SceneManager.switchScene("/fxml/dashboard_event_manager.fxml", "FestAura — Events");
    }

    @FXML
    private void handleFinance() {
        SceneManager.switchScene("/fxml/finance_dashboard.fxml", "FestAura — Revenue");
    }

    @FXML
    private void handleFeedbackReport() {
        SceneManager.switchScene("/fxml/feedback_analytics.fxml", "FestAura — Feedback Analytics");
    }

    @FXML
    private void handleSettings() {
        Navigation.openSettings();
    }

    @FXML
    private void handleResults() {
        SceneManager.switchScene("/fxml/result_entry.fxml", "FestAura — Results");
    }

    @FXML
    private void handlePulse() {
        SceneManager.switchScene("/fxml/pulse_dashboard.fxml", "FestAura — Pulse Analytics");
    }

    @FXML
    private void handleLogout() {
        Navigation.logout();
    }
}
