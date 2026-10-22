package com.festaura.controller;

import com.festaura.dao.StatsDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.service.DashboardService;
import com.festaura.ml.FootfallEstimator;
import com.festaura.service.EventService;
import com.festaura.service.MindService;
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

import java.util.List;

/**
 * Landing screen for Judge, Volunteer and Sponsor. Judges and volunteers see the events they
 * will work (scoring and gate tools arrive in later phases); sponsors get a read-only summary.
 */
public class RoleDashboardController {

    @FXML private Label welcomeLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label messageLabel;
    @FXML private javafx.scene.control.Button resultsButton;
    @FXML private javafx.scene.control.Button dutiesButton;
    @FXML private javafx.scene.control.Button gateButton;
    @FXML private javafx.scene.control.Button faceGateButton;
    @FXML private Label stat1Label;
    @FXML private Label stat1Caption;
    @FXML private Label stat2Label;
    @FXML private Label stat2Caption;
    @FXML private TableView<Event> eventTable;
    @FXML private TableColumn<Event, String> nameColumn;
    @FXML private TableColumn<Event, String> whenColumn;
    @FXML private TableColumn<Event, String> venueColumn;
    @FXML private TableColumn<Event, String> statusColumn;
    @FXML private TableView<StatsDAO.CategoryStat> categoryTable;
    @FXML private TableColumn<StatsDAO.CategoryStat, String> categoryColumn;
    @FXML private TableColumn<StatsDAO.CategoryStat, String> categoryEventsColumn;
    @FXML private TableColumn<StatsDAO.CategoryStat, String> categoryRegsColumn;

    @FXML private javafx.scene.layout.VBox roiBox;
    @FXML private Label roiHeadline;
    @FXML private Label roiDetail;

    private final MindService mindService = new MindService();
    private final EventService eventService = new EventService();
    private final DashboardService dashboardService = new DashboardService();

    private record Data(List<Event> events, DashboardService.Summary summary, List<StatsDAO.CategoryStat> split) {
    }

    @FXML
    private void initialize() {
        User me = Session.getCurrentUser();
        Role role = me.getRole();
        welcomeLabel.setText("Welcome, " + me.getFullName());

        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        whenColumn.setCellValueFactory(c -> new SimpleStringProperty(EventCatalogController.when(c.getValue())));
        venueColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getVenueName() == null ? "" : c.getValue().getVenueName()));
        statusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));
        categoryColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));
        categoryEventsColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().events())));
        categoryRegsColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().registrations())));

        boolean sponsor = role == Role.SPONSOR;
        boolean volunteer = role == Role.VOLUNTEER;
        boolean judge = role == Role.JUDGE;
        resultsButton.setVisible(judge);
        resultsButton.setManaged(judge);
        dutiesButton.setVisible(volunteer);
        dutiesButton.setManaged(volunteer);
        gateButton.setVisible(volunteer);
        gateButton.setManaged(volunteer);
        faceGateButton.setVisible(volunteer);
        faceGateButton.setManaged(volunteer);
        eventTable.setVisible(!sponsor);
        eventTable.setManaged(!sponsor);
        categoryTable.setVisible(sponsor);
        categoryTable.setManaged(sponsor);
        roiBox.setVisible(sponsor);
        roiBox.setManaged(sponsor);
        if (sponsor) {
            roiHeadline.setText("Estimating...");
            FxAsync.run(mindService::sponsorEstimate, est -> {
                var f = est.footfall();
                roiHeadline.setText("Your brand will be seen by ~" + Math.round(f.expected())
                        + " attendees from " + est.colleges() + " colleges");
                roiDetail.setText("Expected footfall " + f.low() + "–" + f.high() + " (" + f.confidencePct()
                        + "% confidence) out of " + f.participants() + " registered participants. Estimated social reach ~"
                        + f.socialReach() + " (assumes each attendee tells " + (int) FootfallEstimator.REACH_MULTIPLIER
                        + " others).");
            }, ex -> roiHeadline.setText("Estimate unavailable: " + FxAsync.message(ex)));
        }
        subtitleLabel.setText(switch (role) {
            case JUDGE -> "Events open for judging (ongoing or recently completed)";
            case VOLUNTEER -> "Events happening at the fest";
            default -> "Fest reach at a glance (view only)";
        });
        stat1Caption.setText(sponsor ? "Participants reached" : "Events to cover");
        stat2Caption.setText(sponsor ? "Event registrations" : "Registered across fest");

        FxAsync.run(() -> {
            List<Event> events = sponsor ? List.of() : eventService.eventsWithStatus(
                    EventStatus.REG_CLOSED, EventStatus.ONGOING, EventStatus.RESULTS_DECLARED);
            return new Data(events, dashboardService.summary(), sponsor ? dashboardService.categorySplit() : List.of());
        }, data -> {
            eventTable.setItems(FXCollections.observableArrayList(data.events()));
            categoryTable.setItems(FXCollections.observableArrayList(data.split()));
            stat1Label.setText(String.valueOf(sponsor ? data.summary().participants() : data.events().size()));
            stat2Label.setText(String.valueOf(data.summary().registrations()));
        }, ex -> messageLabel.setText("Could not load dashboard: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleDuties() {
        SceneManager.switchScene("/fxml/volunteer_duties.fxml", "FestAura — My Duties");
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
    private void handleFaceGate() {
        SceneManager.switchScene("/fxml/face_gate.fxml", "FestAura \u2014 Face Gate");
    }

    @FXML
    private void handleGate() {
        SceneManager.switchScene("/fxml/gate_scan.fxml", "FestAura — Entry Gate");
    }

    @FXML
    private void handleLogout() {
        Navigation.logout();
    }
}
