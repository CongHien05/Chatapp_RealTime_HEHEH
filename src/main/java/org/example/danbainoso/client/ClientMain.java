package org.example.danbainoso.client;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

public class ClientMain extends Application {





    @Override
    public void start(Stage primaryStage) {
        try {
            LoggerUtil.info("===========================================");
            LoggerUtil.info("Starting {} Client v{}", Config.getAppName(), Config.getAppVersion());
            LoggerUtil.info("===========================================");
            String serverHost = Config.getClientServerHost();
            LoggerUtil.info("Target Server: {}:{}", serverHost, Config.getRmiPort());

            // ✨ Test server connection trước
            if (!testServerConnection()) {
                showServerUnavailableDialog();
                Platform.exit();
                return;
            }

            LoggerUtil.info("✓ Server is reachable");

            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/org/example/danbainoso/client/ui/login.fxml")
            );
            Parent root = loader.load();

            Scene scene = new Scene(root, 500, 600);

            primaryStage.setTitle(Config.getAppName());
            primaryStage.setScene(scene);
            primaryStage.setResizable(false);
            primaryStage.show();

            LoggerUtil.info("✓ Client started successfully");

        } catch (Exception e) {
            LoggerUtil.error("Failed to start client", e);
            showErrorDialog("Failed to start application", e.getMessage());
            e.printStackTrace();
            Platform.exit();
        }
    }

    /**
     * Test if server is reachable before starting
     */
    private boolean testServerConnection() {
        String serverIp = Config.getClientServerHost();
        int rmiPort = Config.getRmiPort();

        LoggerUtil.info("Testing connection to {}:{}...", serverIp, rmiPort);

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(serverIp, rmiPort), 3000);
            return true;
        } catch (IOException e) {
            LoggerUtil.error("✗ Cannot reach server at {}:{}", serverIp, rmiPort);
            LoggerUtil.error("Reason: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Show error when server is not available
     */
    private void showServerUnavailableDialog() {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Server Unavailable");
            alert.setHeaderText("Cannot Connect to Server");
            String serverHost = Config.getClientServerHost();
            alert.setContentText(
                    "The chat server at " + serverHost + ":" + Config.getRmiPort() + " is not reachable.\n\n" +
                            "Please make sure:\n" +
                            "1. The server is running\n" +
                            "2. You are connected to the same network\n" +
                            "3. Firewall is not blocking the connection\n" +
                            "4. Server IP address is correct"
            );
            alert.showAndWait();
        });
    }

    /**
     * Show general error dialog
     */
    private void showErrorDialog(String title, String message) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Error");
            alert.setHeaderText(title);
            alert.setContentText(message);
            alert.showAndWait();
        });
    }

    @Override
    public void stop() {
        LoggerUtil.info("Client shutting down...");

        try {
            ClientRMI clientRMI = ClientRMI.getInstance();
            if (clientRMI.isLoggedIn()) {
                clientRMI.logout();
                LoggerUtil.info("User logged out");
            }
        } catch (Exception e) {
            LoggerUtil.error("Error during shutdown", e);
        }

        LoggerUtil.info("Client stopped");
    }

    public static void main(String[] args) {
        launch(args);
    }
}