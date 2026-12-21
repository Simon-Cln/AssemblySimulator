package asmsim.ui;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** The JavaFX application. */
public final class SimulatorApp extends Application {

    public static void launchApp(String[] args) {
        launch(SimulatorApp.class, args);
    }

    @Override
    public void start(Stage stage) {
        SimulatorView view = new SimulatorView(stage);
        Scene scene = new Scene(view.root(), 1240, 780);
        scene.getStylesheets().add(SimulatorApp.class.getResource("simulator.css").toExternalForm());
        stage.setTitle("Assembly Simulator");
        stage.setScene(scene);
        stage.show();
    }
}
