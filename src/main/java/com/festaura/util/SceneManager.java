package com.festaura.util;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.URL;

/**
 * Small helper so every one of the 25 screens can switch to another screen
 * with a single line: SceneManager.switchScene("/fxml/x.fxml", "Title").
 */
public class SceneManager {

    private static Stage stage;

    public static void init(Stage primaryStage) {
        stage = primaryStage;
    }

    public static Stage getStage() {
        return stage;
    }

    /**
     * True while the node's screen is the one on display. Old scenes keep their nodes after a switch, so
     * {@code node.getScene() == null} is never a reliable "left this screen" signal; screens with timers use this.
     */
    public static boolean isShowing(javafx.scene.Node node) {
        return stage != null && node != null && node.getScene() != null && node.getScene() == stage.getScene();
    }

    public static void switchScene(String fxmlPath, String title) {
        load(fxmlPath, title);
    }

    /** Switches scene and returns the controller so callers can pass data to it. */
    public static <T> T switchSceneWithController(String fxmlPath, String title) {
        return load(fxmlPath, title).getController();
    }

    private static FXMLLoader load(String fxmlPath, String title) {
        if (stage == null) {
            throw new IllegalStateException("SceneManager.init(stage) must be called first");
        }
        URL fxml = SceneManager.class.getResource(fxmlPath);
        if (fxml == null) {
            throw new IllegalArgumentException("FXML not found on classpath: " + fxmlPath);
        }
        try {
            FXMLLoader loader = new FXMLLoader(fxml);
            Parent root = loader.load();
            Scene scene = new Scene(root);
            URL css = SceneManager.class.getResource("/css/app.css");
            if (css != null) {
                scene.getStylesheets().add(css.toExternalForm());
            }
            stage.setScene(scene);
            stage.setTitle(title);
            stage.centerOnScreen();
            return loader;
        } catch (IOException e) {
            throw new RuntimeException("Failed to load FXML: " + fxmlPath, e);
        }
    }
}
