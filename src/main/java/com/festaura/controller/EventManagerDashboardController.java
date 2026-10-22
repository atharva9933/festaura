package com.festaura.controller;

import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.service.EmailService;
import com.festaura.service.EventService;
import com.festaura.service.RegistrationService;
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

import java.util.List;

/** Screen 14: Event Manager Dashboard (also used by the Super Admin to manage all events). */
public class EventManagerDashboardController {

    @FXML private Label titleLabel;
    @FXML private Label messageLabel;
    @FXML private TableView<Event> eventTable;
    @FXML private TableColumn<Event, String> nameColumn;
    @FXML private TableColumn<Event, String> categoryColumn;
    @FXML private TableColumn<Event, String> whenColumn;
    @FXML private TableColumn<Event, String> venueColumn;
    @FXML private TableColumn<Event, String> statusColumn;
    @FXML private TableColumn<Event, String> seatsColumn;
    @FXML private TableView<Registration> registrationTable;
    @FXML private TableColumn<Registration, String> participantColumn;
    @FXML private TableColumn<Registration, String> collegeColumn;
    @FXML private TableColumn<Registration, String> emailColumn;
    @FXML private Button editButton;
    @FXML private Button advanceButton;

    private final EventService eventService = new EventService();
    private final RegistrationService registrationService = new RegistrationService();
    private final EmailService emailService = new EmailService();

    @FXML
    private void initialize() {
        titleLabel.setText("Events — " + Session.getCurrentUser().getFullName());
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        categoryColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getCategoryName())));
        whenColumn.setCellValueFactory(c -> new SimpleStringProperty(EventCatalogController.when(c.getValue())));
        venueColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getVenueName())));
        statusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));
        seatsColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getRegisteredCount() + " / " + c.getValue().getMaxParticipants()));
        participantColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getParticipantName()));
        collegeColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getCollegeName())));
        emailColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getParticipantEmail()));

        eventTable.getSelectionModel().selectedItemProperty().addListener((obs, old, ev) -> onSelect(ev));
        onSelect(null);
        reload(null);
    }

    private void onSelect(Event ev) {
        editButton.setDisable(ev == null || !ev.getStatus().isEditable());
        EventStatus next = ev == null ? null : ev.getStatus().next();
        advanceButton.setDisable(next == null);
        advanceButton.setText(next == null ? "Advance status" : "Move to: " + next.getLabel());
        registrationTable.getItems().clear();
        if (ev != null) {
            FxAsync.run(() -> registrationService.forEvent(ev.getEventId()),
                    list -> registrationTable.setItems(FXCollections.observableArrayList(list)),
                    ex -> messageLabel.setText(FxAsync.message(ex)));
        }
    }

    private void reload(Integer keepEventId) {
        FxAsync.run(() -> eventService.managedEvents(Session.getCurrentUser()), (List<Event> events) -> {
            eventTable.setItems(FXCollections.observableArrayList(events));
            if (keepEventId != null) {
                events.stream().filter(e -> e.getEventId() == keepEventId).findFirst()
                        .ifPresent(e -> eventTable.getSelectionModel().select(e));
            }
        }, ex -> messageLabel.setText("Could not load events: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleNew() {
        EventFormController form = SceneManager.switchSceneWithController(
                "/fxml/event_form.fxml", "FestAura — New Event");
        form.setEvent(null);
    }

    @FXML
    private void handleEdit() {
        Event ev = eventTable.getSelectionModel().getSelectedItem();
        if (ev == null) return;
        EventFormController form = SceneManager.switchSceneWithController(
                "/fxml/event_form.fxml", "FestAura — Edit Event");
        form.setEvent(ev);
    }

    @FXML
    private void handleAdvance() {
        Event ev = eventTable.getSelectionModel().getSelectedItem();
        if (ev == null) return;
        advanceButton.setDisable(true);
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText("");
        FxAsync.run(() -> eventService.advanceStatus(Session.getCurrentUser(), ev), status -> {
            messageLabel.getStyleClass().setAll("success-label");
            messageLabel.setText(ev.getName() + " is now: " + status.getLabel());
            reload(ev.getEventId());
            // Feature 2: every status change emails the registered participants (off the UI thread)
            FxAsync.run(() -> emailService.notifyStatusChange(ev, status), delivered -> {
                if (delivered > 0) messageLabel.setText(messageLabel.getText() + " — " + delivered + " email(s) sent.");
            }, null);
        }, ex -> {
            messageLabel.setText(FxAsync.message(ex));
            reload(ev.getEventId());
        });
    }

    @FXML
    private void handleSchedule() {
        SceneManager.switchScene("/fxml/schedule_builder.fxml", "FestAura — Schedule Builder");
    }

    @FXML
    private void handleVolunteers() {
        SceneManager.switchScene("/fxml/volunteer_duties.fxml", "FestAura — Volunteer Duties");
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
    private void handlePulse() {
        SceneManager.switchScene("/fxml/pulse_dashboard.fxml", "FestAura — Pulse Analytics");
    }

    @FXML
    private void handleInsights() {
        SceneManager.switchScene("/fxml/mind_insights.fxml", "FestAura — Mind Insights");
    }

    @FXML
    private void handleBack() {
        if (Session.getCurrentUser().getRole() == com.festaura.model.Role.SUPER_ADMIN) {
            Navigation.goHome();
        } else {
            Navigation.logout();
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
