package com.festaura.controller;

import com.festaura.model.College;
import com.festaura.service.CollegeService;
import com.festaura.service.UserService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/** Screen 6: Participant Registration Form (self-service sign-up). */
public class ParticipantRegistrationController {

    @FXML private TextField nameField;
    @FXML private TextField emailField;
    @FXML private TextField phoneField;
    @FXML private ComboBox<College> collegeCombo;
    @FXML private PasswordField passwordField;
    @FXML private PasswordField confirmField;
    @FXML private Label statusLabel;
    @FXML private Button saveButton;

    private final UserService userService = new UserService();
    private final CollegeService collegeService = new CollegeService();

    @FXML
    private void initialize() {
        FxAsync.run(collegeService::findAll,
                colleges -> collegeCombo.setItems(FXCollections.observableArrayList(colleges)),
                ex -> statusLabel.setText("Could not load colleges: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleSave() {
        String name = nameField.getText(), email = emailField.getText(), phone = phoneField.getText(),
                pw = passwordField.getText(), confirm = confirmField.getText();
        College college = collegeCombo.getValue();
        Integer collegeId = college == null ? null : college.getCollegeId();
        statusLabel.setText("");
        saveButton.setDisable(true);
        FxAsync.run(() -> userService.registerParticipant(name, email, phone, pw, confirm, collegeId),
                user -> Navigation.logout(),
                ex -> {
                    saveButton.setDisable(false);
                    statusLabel.setText(FxAsync.message(ex));
                });
    }

    @FXML
    private void handleCancel() {
        Navigation.logout();
    }
}
