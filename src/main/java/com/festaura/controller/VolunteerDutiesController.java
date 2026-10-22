package com.festaura.controller;

import com.festaura.dao.VolunteerDAO;
import com.festaura.model.Event;
import com.festaura.model.Role;
import com.festaura.model.User;
import com.festaura.service.EventService;
import com.festaura.service.VolunteerService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;

/** Organisers assign shifts; volunteers see their own and check in and out. */
public class VolunteerDutiesController {

    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    @FXML private Label titleLabel;
    @FXML private Label messageLabel;
    @FXML private TableView<VolunteerDAO.Duty> table;
    @FXML private TableColumn<VolunteerDAO.Duty, String> volunteerColumn;
    @FXML private TableColumn<VolunteerDAO.Duty, String> eventColumn;
    @FXML private TableColumn<VolunteerDAO.Duty, String> venueColumn;
    @FXML private TableColumn<VolunteerDAO.Duty, String> shiftColumn;
    @FXML private TableColumn<VolunteerDAO.Duty, String> checkColumn;
    @FXML private TableColumn<VolunteerDAO.Duty, String> stateColumn;
    @FXML private HBox volunteerBar;
    @FXML private Button checkInButton;
    @FXML private Button checkOutButton;
    @FXML private VBox organiserBar;
    @FXML private ComboBox<VolunteerDAO.Volunteer> volunteerCombo;
    @FXML private ComboBox<Event> eventCombo;
    @FXML private DatePicker datePicker;
    @FXML private TextField startField;
    @FXML private TextField endField;
    @FXML private Button removeButton;

    private final VolunteerService volunteerService = new VolunteerService();
    private final EventService eventService = new EventService();
    private boolean organiser;

    @FXML
    private void initialize() {
        User me = Session.getCurrentUser();
        organiser = me.getRole() == Role.SUPER_ADMIN || me.getRole() == Role.EVENT_MANAGER;
        titleLabel.setText(organiser ? "Volunteer Duties" : "My Duties");
        volunteerBar.setVisible(!organiser);
        volunteerBar.setManaged(!organiser);
        organiserBar.setVisible(organiser);
        organiserBar.setManaged(organiser);
        volunteerColumn.setVisible(organiser);

        volunteerColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().volunteer()));
        eventColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().event())));
        venueColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().venue())));
        shiftColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().shiftStart().format(DAY_TIME) + " - " + c.getValue().shiftEnd().format(TIME)));
        checkColumn.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().checkIn() == null ? "-" : c.getValue().checkIn().format(TIME)) + " / "
                        + (c.getValue().checkOut() == null ? "-" : c.getValue().checkOut().format(TIME))));
        stateColumn.setCellValueFactory(c -> new SimpleStringProperty(
                label(VolunteerService.state(c.getValue(), LocalDateTime.now()))));
        table.setPlaceholder(new Label(organiser ? "No duties assigned yet." : "You have no duties yet."));

        checkInButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        checkOutButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        removeButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        volunteerCombo.setConverter(new StringConverter<>() {
            @Override public String toString(VolunteerDAO.Volunteer v) { return v == null ? "" : v.name(); }
            @Override public VolunteerDAO.Volunteer fromString(String s) { return null; }
        });
        eventCombo.setConverter(new StringConverter<>() {
            @Override public String toString(Event e) { return e == null ? "" : e.getName(); }
            @Override public Event fromString(String s) { return null; }
        });

        if (organiser) {
            FxAsync.run(() -> new Object[]{volunteerService.volunteers(me), eventService.managedEvents(me)}, data -> {
                @SuppressWarnings("unchecked") var volunteers = (List<VolunteerDAO.Volunteer>) data[0];
                @SuppressWarnings("unchecked") var events = (List<Event>) data[1];
                volunteerCombo.setItems(FXCollections.observableArrayList(volunteers));
                eventCombo.setItems(FXCollections.observableArrayList(events));
            }, ex -> fail(FxAsync.message(ex)));
        }
        reload();
    }

    private void reload() {
        User me = Session.getCurrentUser();
        FxAsync.run(() -> organiser ? volunteerService.allDuties(me) : volunteerService.myDuties(me),
                duties -> {
                    table.setItems(FXCollections.observableArrayList(duties));
                    table.refresh();
                }, ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleCheckIn() {
        VolunteerDAO.Duty duty = table.getSelectionModel().getSelectedItem();
        if (duty == null) return;
        act(() -> {
            volunteerService.checkIn(Session.getCurrentUser(), duty, LocalDateTime.now());
            return "Checked in.";
        }, null);
    }

    @FXML
    private void handleCheckOut() {
        VolunteerDAO.Duty duty = table.getSelectionModel().getSelectedItem();
        if (duty == null) return;
        act(() -> {
            volunteerService.checkOut(Session.getCurrentUser(), duty, LocalDateTime.now());
            return "Checked out. Thank you!";
        }, null);
    }

    @FXML
    private void handleAssign() {
        VolunteerDAO.Volunteer volunteer = volunteerCombo.getValue();
        Event event = eventCombo.getValue();
        LocalDate date = datePicker.getValue();
        String start = startField.getText();
        String end = endField.getText();
        act(() -> {
            volunteerService.assign(Session.getCurrentUser(), volunteer, event, date, start, end);
            return "Duty assigned.";
        }, () -> {
            startField.clear();
            endField.clear();
        });
    }

    @FXML
    private void handleRemove() {
        VolunteerDAO.Duty duty = table.getSelectionModel().getSelectedItem();
        if (duty == null) return;
        act(() -> {
            volunteerService.remove(Session.getCurrentUser(), duty.dutyId());
            return "Duty removed.";
        }, null);
    }

    private void act(Callable<String> action, Runnable afterSuccess) {
        FxAsync.run(action, msg -> {
            messageLabel.getStyleClass().setAll("success-label");
            messageLabel.setText(msg);
            if (afterSuccess != null) afterSuccess.run();
            reload();
        }, ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleBack() {
        if (Session.getCurrentUser().getRole() == Role.EVENT_MANAGER) {
            SceneManager.switchScene("/fxml/dashboard_event_manager.fxml", "FestAura — Events");
        } else {
            Navigation.goHome();
        }
    }

    private void fail(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    private static String label(VolunteerService.State s) {
        return switch (s) {
            case UPCOMING -> "Upcoming";
            case OPEN -> "Check-in open";
            case CHECKED_IN -> "On duty";
            case DONE -> "Done";
            case MISSED -> "Missed";
        };
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
