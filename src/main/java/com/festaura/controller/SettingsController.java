package com.festaura.controller;

import com.festaura.model.User;
import com.festaura.service.SettingsService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;

/** Account settings for every role. */
public class SettingsController {

    @FXML private Label accountLabel;
    @FXML private Label messageLabel;
    @FXML private PasswordField currentField;
    @FXML private PasswordField newField;
    @FXML private PasswordField confirmField;
    @FXML private Label emailLabel;
    @FXML private Button testEmailButton;
    @FXML private Label folderLabel;

    private final SettingsService settingsService = new SettingsService();

    @FXML
    private void initialize() {
        User me = Session.getCurrentUser();
        accountLabel.setText(me.getFullName() + " (" + me.getEmail() + ") - " + me.getRole().name().replace('_', ' '));
        folderLabel.setText(SettingsService.dataFolder().toString());
        emailLabel.setText("Checking...");
        FxAsync.run(settingsService::emailStatus, emailLabel::setText,
                ex -> emailLabel.setText("Could not read email settings: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleChangePassword() {
        String current = currentField.getText();
        String next = newField.getText();
        String confirm = confirmField.getText();
        FxAsync.run(() -> {
            settingsService.changePassword(Session.getCurrentUser(), current, next, confirm);
            return null;
        }, done -> {
            currentField.clear();
            newField.clear();
            confirmField.clear();
            ok("Password changed.");
        }, ex -> fail(FxAsync.message(ex)));
    }

    @FXML
    private void handleTestEmail() {
        testEmailButton.setDisable(true);
        FxAsync.run(() -> settingsService.sendTestEmail(Session.getCurrentUser()), sent -> {
            testEmailButton.setDisable(false);
            if (sent) ok("Test email sent."); else fail("The email was not delivered. See email.properties.example to set up SMTP.");
        }, ex -> {
            testEmailButton.setDisable(false);
            fail(FxAsync.message(ex));
        });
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
}
