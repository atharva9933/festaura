package com.festaura.controller;

import com.festaura.model.College;
import com.festaura.model.Role;
import com.festaura.service.CollegeService;
import com.festaura.service.UserService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import com.festaura.util.Session;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/** Super Admin creates staff accounts (coordinator, event manager, judge, volunteer, sponsor). */
public class CreateUserController {

    @FXML private TextField nameField;
    @FXML private TextField emailField;
    @FXML private TextField phoneField;
    @FXML private ComboBox<Role> roleCombo;
    @FXML private ComboBox<College> collegeCombo;
    @FXML private PasswordField passwordField;
    @FXML private Label statusLabel;
    @FXML private Button saveButton;

    private final UserService userService = new UserService();
    private final CollegeService collegeService = new CollegeService();

    @FXML
    private void initialize() {
        roleCombo.setItems(FXCollections.observableArrayList(
                Role.COORDINATOR, Role.EVENT_MANAGER, Role.JUDGE, Role.VOLUNTEER, Role.SPONSOR, Role.SUPER_ADMIN));
        FxAsync.run(collegeService::findAll,
                colleges -> collegeCombo.setItems(FXCollections.observableArrayList(colleges)),
                ex -> statusLabel.setText("Could not load colleges: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleSave() {
        String name = nameField.getText(), email = emailField.getText(), phone = phoneField.getText(),
                pw = passwordField.getText();
        Role role = roleCombo.getValue();
        College college = collegeCombo.getValue();
        Integer collegeId = college == null ? null : college.getCollegeId();
        statusLabel.setText("");
        saveButton.setDisable(true);
        FxAsync.run(() -> userService.createUser(Session.getCurrentUser(), name, email, phone, pw, role, collegeId),
                user -> Navigation.goHome(),
                ex -> {
                    saveButton.setDisable(false);
                    statusLabel.setText(FxAsync.message(ex));
                });
    }

    @FXML
    private void handleCancel() {
        Navigation.goHome();
    }
}
