package com.festaura.controller;

import com.festaura.dao.EntryLogDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.service.EventService;
import com.festaura.service.GateService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.time.format.DateTimeFormatter;
import java.util.List;

/** Gate screen (QR mode): a volunteer scans or pastes a pass; the face-recognition gate comes in Phase 4. */
public class GateScanController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    @FXML private ComboBox<Event> eventCombo;
    @FXML private TextField scanField;
    @FXML private Label resultLabel;
    @FXML private TableView<EntryLogDAO.Row> logTable;
    @FXML private TableColumn<EntryLogDAO.Row, String> timeColumn;
    @FXML private TableColumn<EntryLogDAO.Row, String> nameColumn;
    @FXML private TableColumn<EntryLogDAO.Row, String> resultColumn;
    @FXML private TableColumn<EntryLogDAO.Row, String> reasonColumn;

    private final EventService eventService = new EventService();
    private final GateService gateService = new GateService();

    @FXML
    private void initialize() {
        timeColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().time() == null ? "" : c.getValue().time().format(TIME)));
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().participantName()));
        resultColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().result()));
        reasonColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().reason() == null ? "" : c.getValue().reason()));

        eventCombo.valueProperty().addListener((obs, old, ev) -> refreshLog());
        scanField.setDisable(true);
        FxAsync.run(() -> eventService.eventsWithStatus(EventStatus.REG_CLOSED, EventStatus.ONGOING),
                (List<Event> events) -> {
                    eventCombo.setItems(FXCollections.observableArrayList(events));
                    if (events.isEmpty()) {
                        show(false, "No event is open for entry yet (status must be Registration Closed or Ongoing).");
                    } else {
                        eventCombo.getSelectionModel().selectFirst();
                        scanField.setDisable(false);
                        scanField.requestFocus();
                    }
                }, ex -> show(false, "Could not load events: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleScan() {
        Event ev = eventCombo.getValue();
        String payload = scanField.getText();
        if (ev == null || payload == null || payload.isBlank()) return;
        scanField.clear();
        scanField.setDisable(true);
        FxAsync.run(() -> gateService.scan(Session.getCurrentUser(), ev.getEventId(), payload), result -> {
            show(result.granted(), result.message());
            scanField.setDisable(false);
            scanField.requestFocus();
            refreshLog();
        }, ex -> {
            show(false, FxAsync.message(ex));
            scanField.setDisable(false);
        });
    }

    private void refreshLog() {
        Event ev = eventCombo.getValue();
        if (ev == null) return;
        FxAsync.run(() -> gateService.recent(ev.getEventId()),
                rows -> logTable.setItems(FXCollections.observableArrayList(rows)),
                ex -> show(false, FxAsync.message(ex)));
    }

    private void show(boolean ok, String text) {
        resultLabel.getStyleClass().setAll(ok ? "gate-ok" : "gate-denied");
        resultLabel.setText(text);
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }
}
