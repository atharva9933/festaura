package com.festaura.controller;

import com.festaura.dao.FeedbackDAO;
import com.festaura.service.FeedbackService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Organisers' view of ratings and comments, with the post-fest summary PDF. */
public class FeedbackAnalyticsController {

    @FXML private Label summaryLabel;
    @FXML private Label messageLabel;
    @FXML private Label praisedLabel;
    @FXML private Label criticisedLabel;
    @FXML private Label keywordLabel;
    @FXML private TableView<FeedbackDAO.EventRating> table;
    @FXML private TableColumn<FeedbackDAO.EventRating, String> eventColumn;
    @FXML private TableColumn<FeedbackDAO.EventRating, String> responsesColumn;
    @FXML private TableColumn<FeedbackDAO.EventRating, String> averageColumn;

    private final FeedbackService feedbackService = new FeedbackService();

    @FXML
    private void initialize() {
        eventColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().event()));
        responsesColumn.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().responses())));
        averageColumn.setCellValueFactory(c -> new SimpleStringProperty(avg(c.getValue().average())));
        table.setPlaceholder(new Label("No feedback has been submitted yet."));
        FxAsync.run(feedbackService::analytics, a -> {
            table.setItems(FXCollections.observableArrayList(a.byEvent()));
            summaryLabel.setText(a.totalResponses() + " responses, overall average " + avg(a.overallAverage()) + " / 5");
            praisedLabel.setText(lines(a.mostPraised()));
            criticisedLabel.setText(lines(a.mostCriticised()));
            keywordLabel.setText(a.keywords().isEmpty() ? "No comments yet."
                    : a.keywords().stream().map(k -> k.word() + " (" + k.count() + ")").collect(Collectors.joining(", ")));
        }, ex -> messageLabel.setText("Could not load feedback: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleReport() {
        messageLabel.getStyleClass().setAll("muted");
        messageLabel.setText("Building the report...");
        FxAsync.run(feedbackService::generateReport, file -> {
            messageLabel.getStyleClass().setAll("success-label");
            messageLabel.setText("Report saved to " + file);
            try {
                if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(file.toFile());
            } catch (Exception | Error e) {
                // saved; opening the viewer is a courtesy
            }
        }, ex -> {
            messageLabel.getStyleClass().setAll("error-label");
            messageLabel.setText("Could not build the report: " + FxAsync.message(ex));
        });
    }

    @FXML
    private void handleBack() {
        Navigation.goHome();
    }

    private static String lines(List<FeedbackDAO.EventRating> rows) {
        if (rows.isEmpty()) return "Not enough ratings yet.";
        return rows.stream().map(r -> r.event() + " - " + avg(r.average()) + " (" + r.responses() + ")")
                .collect(Collectors.joining("\n"));
    }

    private static String avg(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
