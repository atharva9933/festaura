package com.festaura.controller;

import com.festaura.model.Event;
import com.festaura.model.EventCategory;
import com.festaura.model.EventStatus;
import com.festaura.model.TeamType;
import com.festaura.service.EventService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.util.ArrayList;
import java.util.List;

/** Screen 8: Event Catalog with Filter. */
public class EventCatalogController {

    private static final String ALL = "All";

    @FXML private TextField searchField;
    @FXML private ComboBox<String> categoryCombo;
    @FXML private ComboBox<Object> typeCombo;
    @FXML private ComboBox<Object> statusCombo;
    @FXML private Label messageLabel;
    @FXML private TableView<Event> eventTable;
    @FXML private TableColumn<Event, String> nameColumn;
    @FXML private TableColumn<Event, String> categoryColumn;
    @FXML private TableColumn<Event, String> typeColumn;
    @FXML private TableColumn<Event, String> whenColumn;
    @FXML private TableColumn<Event, String> venueColumn;
    @FXML private TableColumn<Event, String> feeColumn;
    @FXML private TableColumn<Event, String> statusColumn;

    private final EventService eventService = new EventService();
    private final com.festaura.service.SchedulePdfService schedulePdfService = new com.festaura.service.SchedulePdfService();
    private List<Event> all = List.of();

    private record Data(List<Event> events, List<EventCategory> categories) {
    }

    @FXML
    private void initialize() {
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        categoryColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getCategoryName())));
        typeColumn.setCellValueFactory(c -> new SimpleStringProperty(teamLabel(c.getValue())));
        whenColumn.setCellValueFactory(c -> new SimpleStringProperty(when(c.getValue())));
        venueColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().getVenueName())));
        feeColumn.setCellValueFactory(c -> new SimpleStringProperty(fee(c.getValue())));
        statusColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getStatus().getLabel()));

        typeCombo.getItems().add(ALL);
        typeCombo.getItems().addAll((Object[]) TeamType.values());
        typeCombo.setValue(ALL);
        statusCombo.getItems().add(ALL);
        for (EventStatus s : EventStatus.values()) {
            if (s.isVisibleToParticipants()) statusCombo.getItems().add(s);
        }
        statusCombo.setValue(ALL);
        categoryCombo.setValue(ALL);

        searchField.textProperty().addListener((o, a, b) -> applyFilter());
        categoryCombo.valueProperty().addListener((o, a, b) -> applyFilter());
        typeCombo.valueProperty().addListener((o, a, b) -> applyFilter());
        statusCombo.valueProperty().addListener((o, a, b) -> applyFilter());

        eventTable.setRowFactory(tv -> {
            var row = new javafx.scene.control.TableRow<Event>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) openDetail(row.getItem());
            });
            return row;
        });

        FxAsync.run(() -> new Data(eventService.catalog(), eventService.categories()), data -> {
            all = data.events();
            List<String> cats = new ArrayList<>();
            cats.add(ALL);
            data.categories().forEach(c -> cats.add(c.getCategoryName()));
            categoryCombo.setItems(FXCollections.observableArrayList(cats));
            categoryCombo.setValue(ALL);
            applyFilter();
        }, ex -> messageLabel.setText("Could not load events: " + FxAsync.message(ex)));
    }

    private void applyFilter() {
        String category = ALL.equals(categoryCombo.getValue()) ? null : categoryCombo.getValue();
        Object t = typeCombo.getValue();
        Object s = statusCombo.getValue();
        TeamType type = t instanceof TeamType tt ? tt : null;
        EventStatus status = s instanceof EventStatus es ? es : null;
        eventTable.setItems(FXCollections.observableArrayList(
                EventService.filter(all, searchField.getText(), category, type, status)));
    }

    @FXML
    private void handleOpen() {
        Event ev = eventTable.getSelectionModel().getSelectedItem();
        if (ev == null) {
            messageLabel.setText("Select an event first (or double-click a row).");
            return;
        }
        openDetail(ev);
    }

    @FXML
    private void handleSchedulePdf() {
        messageLabel.setText("Building the schedule...");
        FxAsync.run(schedulePdfService::generate, file -> {
            messageLabel.setText("Schedule saved to " + file);
            try {
                if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(file.toFile());
            } catch (Exception | Error e) {
                // saving worked; opening the viewer is a courtesy
            }
        }, ex -> messageLabel.setText("Could not build the schedule: " + FxAsync.message(ex)));
    }

    private void openDetail(Event ev) {
        EventDetailController detail = SceneManager.switchSceneWithController(
                "/fxml/event_detail.fxml", "FestAura — " + ev.getName());
        detail.setEvent(ev.getEventId());
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }

    static String when(Event e) {
        if (e.getSlotDate() == null) return "Not scheduled";
        String time = e.getStartTime() == null ? "" : " " + e.getStartTime() + (e.getEndTime() == null ? "" : "–" + e.getEndTime());
        return e.getSlotDate() + time;
    }

    static String teamLabel(Event e) {
        return switch (e.getTeamType()) {
            case SOLO -> "Solo";
            case DUO -> "Duo";
            case TEAM -> "Team " + e.getMinTeamSize() + "–" + e.getMaxTeamSize();
        };
    }

    static String fee(Event e) {
        return e.getEntryFee() == null || e.getEntryFee().signum() == 0 ? "Free" : "₹" + e.getEntryFee().stripTrailingZeros().toPlainString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
