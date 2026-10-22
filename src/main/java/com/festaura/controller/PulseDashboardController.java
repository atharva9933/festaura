package com.festaura.controller;

import com.festaura.dao.PulseDAO;
import com.festaura.report.PulseCharts;
import com.festaura.service.PulseService;
import com.festaura.util.ChartImages;
import com.festaura.util.FxAsync;
import com.festaura.util.SceneManager;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import java.awt.image.BufferedImage;
import java.time.LocalTime;
import java.util.List;

/** Pulse: live analytics dashboard (refreshes itself every 15 seconds while the screen is open). */
public class PulseDashboardController {

    private static final int REFRESH_SECONDS = 15;

    @FXML private Label updatedLabel;
    @FXML private Label messageLabel;
    @FXML private Label registrationsLabel;
    @FXML private Label entriesLabel;
    @FXML private Label lastHourLabel;
    @FXML private Label deniedLabel;
    @FXML private ImageView trendView;
    @FXML private ImageView collegeView;
    @FXML private GridPane heatmapGrid;
    @FXML private VBox fillBox;

    private final PulseService pulseService = new PulseService();
    private Timeline timeline;

    /** Chart images are drawn off the FX thread; this carries them back with the data. */
    private record Frame(PulseService.Snapshot snapshot, BufferedImage trend, BufferedImage colleges) {
    }

    @FXML
    private void initialize() {
        refresh();
        timeline = new Timeline(new KeyFrame(Duration.seconds(REFRESH_SECONDS), e -> {
            if (!SceneManager.isShowing(trendView)) {
                timeline.stop();
            } else {
                refresh();
            }
        }));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();
    }

    private void refresh() {
        FxAsync.run(() -> {
            PulseService.Snapshot s = pulseService.snapshot();
            if (s == null) return null;
            BufferedImage trend = PulseCharts.render(PulseCharts.registrationTrend(s.trend()), 480, 300);
            BufferedImage colleges = PulseCharts.render(
                    PulseCharts.collegePoints(s.leaderboard().stream().limit(8).toList()), 480, 300);
            return new Frame(s, trend, colleges);
        }, frame -> {
            if (frame == null) {
                messageLabel.setText("No fest found yet.");
                return;
            }
            messageLabel.setText("");
            show(frame);
        }, ex -> messageLabel.setText("Could not load analytics: " + FxAsync.message(ex)));
    }

    private void show(Frame f) {
        PulseDAO.LiveCounts c = f.snapshot().counts();
        registrationsLabel.setText(String.valueOf(c.registrations()));
        entriesLabel.setText(String.valueOf(c.entriesGranted()));
        lastHourLabel.setText(String.valueOf(c.entriesLastHour()));
        deniedLabel.setText(String.valueOf(c.entriesDenied()));
        updatedLabel.setText("Updated " + LocalTime.now().withNano(0));
        trendView.setImage(ChartImages.toFx(f.trend()));
        collegeView.setImage(ChartImages.toFx(f.colleges()));
        drawHeatmap(f.snapshot().heatmap());
        drawFill(f.snapshot().topEvents());
    }

    private void drawHeatmap(PulseService.Heatmap map) {
        heatmapGrid.getChildren().clear();
        for (int c = 0; c < map.slots().size(); c++) {
            Label head = new Label(map.slots().get(c));
            head.setStyle("-fx-font-size: 10px; -fx-text-fill: #6B6480;");
            heatmapGrid.add(head, c + 1, 0);
        }
        for (int r = 0; r < map.venues().size(); r++) {
            heatmapGrid.add(new Label(map.venues().get(r)), 0, r + 1);
            for (int c = 0; c < map.slots().size(); c++) {
                int v = map.values()[r][c];
                Label cell = new Label(v < 0 ? "" : String.valueOf(v));
                cell.setAlignment(Pos.CENTER);
                cell.setMinSize(64, 28);
                double t = map.max() == 0 || v < 0 ? 0 : (double) v / map.max();
                Color bg = v < 0 ? Color.web("#F1F0F7") : Color.web("#EDE9FE").interpolate(Color.web("#4C1D95"), t);
                String text = t > 0.55 ? "white" : "#211C3D";
                cell.setStyle("-fx-background-color: " + hex(bg) + "; -fx-text-fill: " + text
                        + "; -fx-background-radius: 4; -fx-font-size: 11px;");
                heatmapGrid.add(cell, c + 1, r + 1);
            }
        }
    }

    private void drawFill(List<PulseDAO.EventFill> events) {
        fillBox.getChildren().clear();
        for (PulseDAO.EventFill e : events) {
            Label name = new Label(e.event());
            name.setMinWidth(200);
            ProgressBar bar = new ProgressBar(e.capacity() <= 0 ? 0 : Math.min(1.0, (double) e.registered() / e.capacity()));
            bar.setPrefWidth(360);
            Label count = new Label(e.registered() + " / " + e.capacity());
            HBox row = new HBox(12, name, bar, count);
            row.setAlignment(Pos.CENTER_LEFT);
            fillBox.getChildren().add(row);
        }
    }

    private static String hex(Color c) {
        return String.format("#%02X%02X%02X", (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255), (int) Math.round(c.getBlue() * 255));
    }

    @FXML
    private void handleLeaderboard() {
        stop();
        SceneManager.switchScene("/fxml/leaderboard.fxml", "FestAura - Leaderboard");
    }

    @FXML
    private void handleBack() {
        stop();
        com.festaura.util.Navigation.goHome();
    }

    private void stop() {
        if (timeline != null) timeline.stop();
    }
}
