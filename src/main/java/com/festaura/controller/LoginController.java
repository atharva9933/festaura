package com.festaura.controller;

import com.festaura.model.User;
import com.festaura.service.UserService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.SceneManager;
import com.festaura.util.Session;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class LoginController {

    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private Label errorLabel;
    @FXML private Button loginButton;

    private final UserService userService = new UserService();

    @FXML
    private void handleLogin() {
        String email = emailField.getText();
        String password = passwordField.getText();
        errorLabel.setText("");
        loginButton.setDisable(true);

        FxAsync.run(() -> userService.login(email, password), (User user) -> {
            loginButton.setDisable(false);
            if (user == null) {
                errorLabel.setText("Invalid email or password.");
                return;
            }
            Session.setCurrentUser(user);
            Navigation.goHome();
        }, ex -> {
            loginButton.setDisable(false);
            errorLabel.setText(FxAsync.message(ex));
        });
    }

    @FXML
    private void handleVerifyCertificate() {
        SceneManager.switchScene("/fxml/verify_certificate.fxml", "FestAura — Verify Certificate");
    }

    @FXML
    private void handleLeaderboard() {
        SceneManager.switchScene("/fxml/leaderboard.fxml", "FestAura — Leaderboard");
    }

    @FXML
    private void handleSignUp() {
        SceneManager.switchScene("/fxml/register_participant.fxml", "FestAura — Participant Registration");
    }
}
