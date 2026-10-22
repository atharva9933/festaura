package com.festaura.controller;

import com.festaura.dao.MlDAO;
import com.festaura.service.MindService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.util.StringConverter;

/** Organiser view of the Mind layer: interest clusters and the no-show forecast per event. */
public class MindInsightsController {

    @FXML private Label messageLabel;
    @FXML private Label forecastLabel;
    @FXML private Button retrainButton;
    @FXML private ComboBox<MlDAO.UpcomingEvent> eventCombo;
    @FXML private TableView<MlDAO.ClusterCount> clusterTable;
    @FXML private TableColumn<MlDAO.ClusterCount, String> clusterColumn;
    @FXML private TableColumn<MlDAO.ClusterCount, String> clusterSizeColumn;
    @FXML private TableView<MlDAO.ForecastRow> forecastTable;
    @FXML private TableColumn<MlDAO.ForecastRow, String> participantColumn;
    @FXML private TableColumn<MlDAO.ForecastRow, String> collegeColumn;
    @FXML private TableColumn<MlDAO.ForecastRow, String> probColumn;

    private final MindService mindService = new MindService();

    @FXML
    private void initialize() {
        clusterColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().label()));
        clusterSizeColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().participants())));
        participantColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().participant()));
        collegeColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().college() == null ? "" : c.getValue().college()));
        probColumn.setCellValueFactory(c -> new SimpleStringProperty(Math.round(c.getValue().probShow() * 100) + "%"));
        clusterTable.setPlaceholder(new Label("No clusters yet. Press \"Retrain models\"."));
        forecastTable.setPlaceholder(new Label("Choose an event to see its forecast."));
        eventCombo.setConverter(new StringConverter<>() {
            @Override public String toString(MlDAO.UpcomingEvent e) { return e == null ? "" : e.name(); }
            @Override public MlDAO.UpcomingEvent fromString(String s) { return null; }
        });
        eventCombo.valueProperty().addListener((obs, old, ev) -> showForecast(ev));
        loadSaved();
    }

    private void loadSaved() {
        FxAsync.run(() -> new Object[]{mindService.clusterCounts(), mindService.predictedEvents()}, data -> {
            @SuppressWarnings("unchecked")
            var clusters = (java.util.List<MlDAO.ClusterCount>) data[0];
            @SuppressWarnings("unchecked")
            var events = (java.util.List<MlDAO.UpcomingEvent>) data[1];
            clusterTable.setItems(FXCollections.observableArrayList(clusters));
            eventCombo.setItems(FXCollections.observableArrayList(events));
            if (clusters.isEmpty() && events.isEmpty()) {
                messageLabel.setText("No models trained yet. Press \"Retrain models\" to build them from the registration history.");
            }
        }, ex -> messageLabel.setText("Could not load insights: " + FxAsync.message(ex)));
    }

    private void showForecast(MlDAO.UpcomingEvent ev) {
        forecastTable.getItems().clear();
        forecastLabel.setText("");
        if (ev == null) return;
        FxAsync.run(() -> mindService.forecast(ev.eventId()), f -> {
            forecastTable.setItems(FXCollections.observableArrayList(f.rows()));
            forecastLabel.setText("Expected attendance: " + Math.round(f.expectedAttendance())
                    + " out of " + f.registered() + " registered");
        }, ex -> messageLabel.setText("Could not load forecast: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleRetrain() {
        retrainButton.setDisable(true);
        messageLabel.setText("Training models...");
        FxAsync.run(mindService::retrain, report -> {
            retrainButton.setDisable(false);
            String accuracy = Double.isNaN(report.accuracy()) ? "not enough history to validate"
                    : "cross-validated accuracy " + Math.round(report.accuracy() * 100) + "%";
            messageLabel.setText("Trained: " + report.predictions() + " registrations forecast, " + accuracy + ".");
            loadSaved();
        }, ex -> {
            retrainButton.setDisable(false);
            messageLabel.setText("Training failed: " + FxAsync.message(ex));
        });
    }

    @FXML
    private void handleBack() {
        SceneManager.switchScene("/fxml/dashboard_event_manager.fxml", "FestAura — Events");
    }
}
