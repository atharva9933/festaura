package com.festaura;

import com.festaura.controller.FaceGateController;
import com.festaura.util.FxAsync;
import com.festaura.util.SceneManager;
import com.festaura.vision.OpenCvFaceAnalyzer;
import javafx.application.Application;
import javafx.stage.Stage;

public class App extends Application {

    @Override
    public void stop() {
        FaceGateController.shutdownCamera();
    }

    @Override
    public void start(Stage primaryStage) {
        SceneManager.init(primaryStage);
        SceneManager.switchScene("/fxml/login.fxml", "FestAura — Login");
        primaryStage.show();

        // Load the OpenCV natives once at startup, off the UI thread so the login screen appears immediately.
        FxAsync.run(() -> {
            OpenCvFaceAnalyzer.ensureNativesLoaded();
            return true;
        }, ok -> { }, ex -> System.err.println("OpenCV failed to load: " + FxAsync.message(ex)));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
