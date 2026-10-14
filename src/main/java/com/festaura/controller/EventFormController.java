package com.festaura.controller;

import com.festaura.model.Event;
import com.festaura.model.EventCategory;
import com.festaura.model.Fest;
import com.festaura.model.TeamType;
import com.festaura.model.Venue;
import com.festaura.service.EventService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Create / edit an event (Feature 2), including its optional date, time and venue. */
public class EventFormController {

    @FXML private Label titleLabel;
    @FXML private ComboBox<Fest> festCombo;
    @FXML private TextField nameField;
    @FXML private ComboBox<EventCategory> categoryCombo;
    @FXML private TextArea descriptionField;
    @FXML private TextField maxParticipantsField;
    @FXML private ComboBox<TeamType> teamTypeCombo;
    @FXML private TextField minTeamField;
    @FXML private TextField maxTeamField;
    @FXML private TextField feeField;
    @FXML private ComboBox<String> venueCombo;
    @FXML private DatePicker datePicker;
    @FXML private TextField startField;
    @FXML private TextField endField;
    @FXML private Label statusLabel;
    @FXML private Button saveButton;

    private final EventService eventService = new EventService();
    private Event editing;

    private record Lookups(List<Fest> fests, List<EventCategory> categories) {
    }

    @FXML
    private void initialize() {
        teamTypeCombo.setItems(FXCollections.observableArrayList(TeamType.values()));
        teamTypeCombo.setValue(TeamType.SOLO);
        venueCombo.setEditable(true);
        teamTypeCombo.valueProperty().addListener((obs, old, t) -> {
            boolean team = t == TeamType.TEAM;
            minTeamField.setDisable(!team);
            maxTeamField.setDisable(!team);
        });
        minTeamField.setDisable(true);
        maxTeamField.setDisable(true);
        festCombo.valueProperty().addListener((obs, old, fest) -> loadVenues(fest));
        saveButton.setDisable(true);
    }

    /** Called by the dashboard right after the scene loads; null means "new event". */
    public void setEvent(Event event) {
        this.editing = event;
        titleLabel.setText(event == null ? "New Event" : "Edit Event");
        FxAsync.run(() -> new Lookups(eventService.fests(), eventService.categories()), lookups -> {
            festCombo.setItems(FXCollections.observableArrayList(lookups.fests()));
            categoryCombo.setItems(FXCollections.observableArrayList(lookups.categories()));
            if (event == null) {
                if (!lookups.fests().isEmpty()) festCombo.setValue(lookups.fests().get(0));
            } else {
                fill(event, lookups);
            }
            saveButton.setDisable(false);
        }, ex -> statusLabel.setText("Could not load form: " + FxAsync.message(ex)));
    }

    private void fill(Event e, Lookups lookups) {
        lookups.fests().stream().filter(f -> f.getFestId() == e.getFestId()).findFirst().ifPresent(festCombo::setValue);
        lookups.categories().stream().filter(c -> e.getCategoryId() != null && c.getCategoryId() == e.getCategoryId())
                .findFirst().ifPresent(categoryCombo::setValue);
        nameField.setText(e.getName());
        descriptionField.setText(e.getDescription());
        maxParticipantsField.setText(String.valueOf(e.getMaxParticipants()));
        teamTypeCombo.setValue(e.getTeamType());
        minTeamField.setText(String.valueOf(e.getMinTeamSize()));
        maxTeamField.setText(String.valueOf(e.getMaxTeamSize()));
        feeField.setText(e.getEntryFee() == null ? "0" : e.getEntryFee().toPlainString());
        venueCombo.setValue(e.getVenueName());
        datePicker.setValue(e.getSlotDate());
        startField.setText(e.getStartTime() == null ? "" : e.getStartTime().toString());
        endField.setText(e.getEndTime() == null ? "" : e.getEndTime().toString());
    }

    private void loadVenues(Fest fest) {
        if (fest == null) return;
        FxAsync.run(() -> eventService.venues(fest.getFestId()), venues -> {
            String current = venueCombo.getEditor().getText();
            venueCombo.setItems(FXCollections.observableArrayList(
                    venues.stream().map(Venue::getVenueName).toList()));
            venueCombo.getEditor().setText(current);
        }, ex -> statusLabel.setText(FxAsync.message(ex)));
    }

    @FXML
    private void handleSave() {
        statusLabel.setText("");
        Event ev = editing == null ? new Event() : editing;
        Fest fest = festCombo.getValue();
        EventCategory category = categoryCombo.getValue();
        String venue = venueCombo.getEditor().getText();
        LocalDate date = datePicker.getValue();
        LocalTime start, end;
        try {
            ev.setFestId(fest == null ? 0 : fest.getFestId());
            ev.setName(nameField.getText() == null ? "" : nameField.getText().trim());
            ev.setCategoryId(category == null ? null : category.getCategoryId());
            ev.setDescription(descriptionField.getText());
            ev.setMaxParticipants(EventService.parsePositiveInt(maxParticipantsField.getText(), "Max participants"));
            ev.setTeamType(teamTypeCombo.getValue());
            if (ev.getTeamType() == TeamType.TEAM) {
                ev.setMinTeamSize(EventService.parsePositiveInt(minTeamField.getText(), "Min team size"));
                ev.setMaxTeamSize(EventService.parsePositiveInt(maxTeamField.getText(), "Max team size"));
            }
            ev.setEntryFee(EventService.parseFee(feeField.getText()));
            start = EventService.parseTime(startField.getText(), "Start time");
            end = EventService.parseTime(endField.getText(), "End time");
        } catch (RuntimeException ex) {
            statusLabel.setText(FxAsync.message(ex));
            return;
        }

        saveButton.setDisable(true);
        FxAsync.run(() -> eventService.save(Session.getCurrentUser(), ev, venue, date, start, end),
                saved -> goBack(),
                ex -> {
                    saveButton.setDisable(false);
                    statusLabel.setText(FxAsync.message(ex));
                });
    }

    @FXML
    private void handleCancel() {
        goBack();
    }

    private void goBack() {
        SceneManager.switchScene("/fxml/dashboard_event_manager.fxml", Navigation.homeTitle(Session.getCurrentUser().getRole()));
    }
}
