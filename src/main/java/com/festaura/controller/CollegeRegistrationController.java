package com.festaura.controller;

import com.festaura.service.CollegeService;
import com.festaura.util.FxAsync;
import com.festaura.util.Navigation;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

public class CollegeRegistrationController {

    @FXML private TextField nameField;
    @FXML private TextField cityField;
    @FXML private TextField affiliationField;
    @FXML private TextField contactField;
    @FXML private TextField maxParticipantsField;
    @FXML private Label statusLabel;
    @FXML private Button saveButton;

    private final CollegeService collegeService = new CollegeService();

    @FXML
    private void handleSave() {
        String name = nameField.getText(), city = cityField.getText(), aff = affiliationField.getText(),
                contact = contactField.getText(), max = maxParticipantsField.getText();
        statusLabel.setText("");
        saveButton.setDisable(true);
        FxAsync.run(() -> collegeService.register(name, city, aff, contact, max),
                college -> Navigation.goHome(),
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
