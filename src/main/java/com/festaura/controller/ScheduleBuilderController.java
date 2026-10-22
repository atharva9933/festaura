package com.festaura.controller;

import com.festaura.model.Event;
import com.festaura.service.EventService;
import com.festaura.service.ScheduleService;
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
import javafx.scene.control.ListView;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Event managers move events between venues and slots; clashes at the same venue are refused. */
public class ScheduleBuilderController {

    @FXML private Label messageLabel;
    @FXML private TableView<Event> table;
    @FXML private TableColumn<Event, String> nameColumn;
    @FXML private TableColumn<Event, String> dateColumn;
    @FXML private TableColumn<Event, String> timeColumn;
    @FXML private TableColumn<Event, String> venueColumn;
    @FXML private TableColumn<Event, String> statusColumn;
    @FXML private TableColumn<Event, String> flagColumn;
    @FXML private ComboBox<String> venueCombo;
    @FXML private DatePicker datePicker;
    @FXML private TextField startField;
    @FXML private TextField endField;
    @FXML private Button saveButton;
    @FXML private ListView<String> conflictList;

    private final EventService eventService = new EventService();
    private final ScheduleService scheduleService = new ScheduleService();
    private Set<Integer> flagged = new HashSet<>();

    private record Data(List<Event> events, List<ScheduleService.Conflict> conflicts, List<String> venues) {
    }

    @FXML
    private void initialize() {
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        dateColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getSlotDate() == null ? "Not scheduled" : c.getValue().getSlotDate().toString()));
        timeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStartTime() == null ? ""
                : c.getValue().getStartTime() + "-" + c.getValue().getEndTime()));
        venueColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getVenueName())));
        statusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));
        flagColumn.setCellValueFactory(c -> new SimpleStringProperty(flagged.contains(c.getValue().getEventId()) ? "Conflict" : ""));
        saveButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, ev) -> fillForm(ev));
        reload(null);
    }

    private void fillForm(Event ev) {
        if (ev == null) return;
        venueCombo.getEditor().setText(nz(ev.getVenueName()));
        datePicker.setValue(ev.getSlotDate());
        startField.setText(ev.getStartTime() == null ? "" : ev.getStartTime().toString());
        endField.setText(ev.getEndTime() == null ? "" : ev.getEndTime().toString());
    }

    private void reload(Integer keepEventId) {
        FxAsync.run(() -> {
            List<Event> events = eventService.managedEvents(Session.getCurrentUser());
            var conflicts = scheduleService.allConflicts();
            List<String> venues = events.stream().map(Event::getVenueName).filter(v -> v != null).distinct().sorted().toList();
            return new Data(events, conflicts, venues);
        }, data -> {
            flagged = new HashSet<>();
            data.conflicts().forEach(c -> {
                flagged.add(c.event().getEventId());
                if (c.other() != null) flagged.add(c.other().getEventId());
            });
            table.setItems(FXCollections.observableArrayList(data.events()));
            table.refresh();
            venueCombo.setItems(FXCollections.observableArrayList(data.venues()));
            conflictList.setItems(FXCollections.observableArrayList(data.conflicts().isEmpty()
                    ? List.of("No conflicts found.")
                    : data.conflicts().stream().map(c -> (c.kind() == ScheduleService.Kind.VENUE_CLASH ? "CLASH: " : "WARNING: ")
                            + c.text()).collect(Collectors.toList())));
            if (keepEventId != null) {
                data.events().stream().filter(e -> e.getEventId() == keepEventId).findFirst()
                        .ifPresent(e -> table.getSelectionModel().select(e));
            }
        }, ex -> fail("Could not load the schedule: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleSave() {
        Event ev = table.getSelectionModel().getSelectedItem();
        if (ev == null) return;
        String venue = venueCombo.getEditor().getText();
        LocalDate date = datePicker.getValue();
        String start = startField.getText();
        String end = endField.getText();
        saveButton.setDisable(true);
        FxAsync.run(() -> scheduleService.reschedule(Session.getCurrentUser(), ev, venue, date, start, end), mailed -> {
            ok("Schedule updated" + (mailed > 0 ? " and " + mailed + " participant(s) emailed." : "."));
            saveButton.setDisable(false);
            reload(ev.getEventId());
        }, ex -> {
            saveButton.setDisable(false);
            fail(FxAsync.message(ex));
        });
    }

    @FXML
    private void handleBack() {
        SceneManager.switchScene("/fxml/dashboard_event_manager.fxml", "FestAura — Events");
    }

    private void ok(String text) {
        messageLabel.getStyleClass().setAll("success-label");
        messageLabel.setText(text);
    }

    private void fail(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
