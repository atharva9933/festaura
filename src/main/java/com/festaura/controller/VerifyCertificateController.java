package com.festaura.controller;

import com.festaura.service.CertificateService;
import com.festaura.util.FxAsync;
import com.festaura.util.SceneManager;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/** Public screen: anyone can check that a certificate ID was really issued. */
public class VerifyCertificateController {

    @FXML private TextField codeField;
    @FXML private Label resultLabel;

    private final CertificateService certificateService = new CertificateService();

    @FXML
    private void handleVerify() {
        String code = codeField.getText();
        resultLabel.setText("Checking...");
        FxAsync.run(() -> certificateService.verify(code), info -> {
            if (info == null) {
                resultLabel.setText("No certificate with that ID was issued by FestAura.");
            } else {
                resultLabel.setText("Valid certificate: " + info.holder() + " - "
                        + CertificateService.ordinal(info.position()) + " place in " + info.event()
                        + (info.issuedAt() == null ? "" : " (issued " + info.issuedAt().toLocalDate() + ")"));
            }
        }, ex -> resultLabel.setText("Could not check: " + FxAsync.message(ex)));
    }

    @FXML
    private void handleBack() {
        SceneManager.switchScene("/fxml/login.fxml", "FestAura - Login");
    }
}
