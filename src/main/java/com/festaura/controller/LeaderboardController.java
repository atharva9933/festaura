package com.festaura.controller;

import com.festaura.service.PulseService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.util.Duration;

/** Public leaderboard screen: needs no login, so it can run on a lobby display. */
public class LeaderboardController {

    private static final int REFRESH_SECONDS = 15;

    @FXML private Label messageLabel;
    @FXML private TableView<PulseService.LeaderEntry> table;
    @FXML private TableColumn<PulseService.LeaderEntry, String> rankColumn;
    @FXML private TableColumn<PulseService.LeaderEntry, String> collegeColumn;
    @FXML private TableColumn<PulseService.LeaderEntry, String> pointsColumn;
    @FXML private TableColumn<PulseService.LeaderEntry, String> medalsColumn;
    @FXML private TableColumn<PulseService.LeaderEntry, String> attendedColumn;
    @FXML private TableColumn<PulseService.LeaderEntry, String> participantsColumn;

    private final PulseService pulseService = new PulseService();
    private Timeline timeline;

    @FXML
    private void initialize() {
        rankColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().rank())));
        collegeColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().college()));
        pointsColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().points())));
        medalsColumn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().firsts() + " / " + c.getValue().seconds() + " / " + c.getValue().thirds()));
        attendedColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().attended())));
        participantsColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().participants())));
        table.setPlaceholder(new Label("No scores yet."));
        refresh();
        timeline = new Timeline(new KeyFrame(Duration.seconds(REFRESH_SECONDS), e -> {
            if (!SceneManager.isShowing(table)) timeline.stop(); else refresh();
        }));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();
    }

    private void refresh() {
        FxAsync.run(pulseService::leaderboard, rows -> {
            messageLabel.setText("");
            table.setItems(FXCollections.observableArrayList(rows));
        }, ex -> messageLabel.setText("Could not load leaderboard: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleBack() {
        if (timeline != null) timeline.stop();
        if (Session.getCurrentUser() == null) {
            SceneManager.switchScene("/fxml/login.fxml", "FestAura - Login");
        } else {
            Navigation.goHome();
        }
    }
}
