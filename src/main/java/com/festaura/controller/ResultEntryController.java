package com.festaura.controller;

import com.festaura.dao.ResultDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.User;
import com.festaura.service.CertificateService;
import com.festaura.service.EventService;
import com.festaura.service.ResultService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.util.Locale;

/** Judges score participants of Ongoing events and declare the results. */
public class ResultEntryController {

    @FXML private ComboBox<Event> eventCombo;
    @FXML private Label statusLabel;
    @FXML private Label messageLabel;
    @FXML private TableView<ResultDAO.ScoreRow> table;
    @FXML private TableColumn<ResultDAO.ScoreRow, String> participantColumn;
    @FXML private TableColumn<ResultDAO.ScoreRow, String> collegeColumn;
    @FXML private TableColumn<ResultDAO.ScoreRow, String> myScoreColumn;
    @FXML private TableColumn<ResultDAO.ScoreRow, String> averageColumn;
    @FXML private TableColumn<ResultDAO.ScoreRow, String> judgesColumn;
    @FXML private TextField scoreField;
    @FXML private TextField remarksField;
    @FXML private Button saveButton;
    @FXML private Button declareButton;

    private final ResultService resultService = new ResultService();
    private final EventService eventService = new EventService();

    @FXML
    private void initialize() {
        participantColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        collegeColumn.setCellValueFactory(c -> new SimpleStringProperty(nz(c.getValue().college())));
        myScoreColumn.setCellValueFactory(c -> new SimpleStringProperty(fmt(c.getValue().myScore())));
        averageColumn.setCellValueFactory(c -> new SimpleStringProperty(fmt(c.getValue().average())));
        judgesColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().judges())));
        table.setPlaceholder(new Label("Choose an event to see its participants."));
        eventCombo.setConverter(new StringConverter<>() {
            @Override public String toString(Event e) { return e == null ? "" : e.getName(); }
            @Override public Event fromString(String s) { return null; }
        });
        saveButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        declareButton.setDisable(true);
        eventCombo.valueProperty().addListener((obs, old, ev) -> onEvent(ev));
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, row) -> {
            if (row != null && row.myScore() != null) scoreField.setText(fmt(row.myScore()));
        });

        FxAsync.run(() -> eventService.eventsWithStatus(EventStatus.ONGOING, EventStatus.RESULTS_DECLARED),
                events -> eventCombo.setItems(FXCollections.observableArrayList(events)),
                ex -> fail("Could not load events: " + FxAsync.message(ex)));
    }

    private void onEvent(Event ev) {
        table.getItems().clear();
        scoreField.clear();
        remarksField.clear();
        boolean open = ev != null && ev.getStatus() == EventStatus.ONGOING;
        declareButton.setDisable(!open);
        scoreField.setDisable(!open);
        remarksField.setDisable(!open);
        statusLabel.setText(ev == null ? "" : open ? "Scoring is open" : "Results already declared (read only)");
        if (ev != null) reload(null);
    }

    private void reload(Integer keepUserId) {
        Event ev = eventCombo.getValue();
        User me = Session.getCurrentUser();
        if (ev == null) return;
        FxAsync.run(() -> resultService.scoreboard(me, ev.getEventId()), rows -> {
            table.setItems(FXCollections.observableArrayList(rows));
            if (keepUserId != null) {
                rows.stream().filter(r -> r.userId() == keepUserId).findFirst()
                        .ifPresent(r -> table.getSelectionModel().select(r));
            }
        }, ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleSaveScore() {
        Event ev = eventCombo.getValue();
        ResultDAO.ScoreRow row = table.getSelectionModel().getSelectedItem();
        if (ev == null || row == null) return;
        String score = scoreField.getText();
        String remarks = remarksField.getText();
        User me = Session.getCurrentUser();
        FxAsync.run(() -> {
            resultService.saveScore(me, ev.getEventId(), row.userId(), score, remarks);
            return null;
        }, done -> {
            ok("Saved " + row.name() + ".");
            scoreField.clear();
            remarksField.clear();
            reload(null);
        }, ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleDeclare() {
        Event ev = eventCombo.getValue();
        if (ev == null) return;
        declareButton.setDisable(true);
        User me = Session.getCurrentUser();
        FxAsync.run(() -> resultService.declare(me, ev.getEventId()), report -> {
            StringBuilder sb = new StringBuilder("Results declared: ");
            for (ResultDAO.Winner w : report.winners()) {
                sb.append(CertificateService.ordinal(w.position())).append(" ").append(w.name()).append("; ");
            }
            sb.append(report.certificates()).append(" certificate(s) issued, ").append(report.emailsSent())
                    .append(" email(s) sent.");
            ev.setStatus(EventStatus.RESULTS_DECLARED);
            ok(sb.toString());
            onEventAfterDeclare(ev);
        }, ex -> {
            declareButton.setDisable(false);
            fail(FxAsync.message(ex));
        });
    }

    private void onEventAfterDeclare(Event ev) {
        statusLabel.setText("Results already declared (read only)");
        scoreField.setDisable(true);
        remarksField.setDisable(true);
        reload(null);
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }

    private void ok(String text) {
        messageLabel.getStyleClass().setAll("success-label");
        messageLabel.setText(text);
    }

    private void fail(String text) {
        messageLabel.getStyleClass().setAll("error-label");
        messageLabel.setText(text);
    }

    private static String fmt(Double v) {
        return v == null ? "-" : String.format(Locale.ROOT, "%.2f", v);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
