package com.festaura;

import com.festaura.util.SceneManager;
import javafx.application.Application;
import javafx.stage.Stage;

public class App extends Application {

    @Override
    public void start(Stage primaryStage) {
        SceneManager.init(primaryStage);
        SceneManager.switchScene("/fxml/login.fxml", "FestAura — Login");
        primaryStage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
