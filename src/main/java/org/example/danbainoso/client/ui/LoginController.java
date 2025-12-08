package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import org.example.danbainoso.client.ClientRMI;
import org.example.danbainoso.client.NotificationManager;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Optional;

public class LoginController {

    @FXML
    private TextField usernameField;

    @FXML
    private PasswordField passwordField;

    @FXML
    private Button loginButton;

    @FXML
    private Button registerButton;

    @FXML
    private Label statusLabel;

    @FXML
    private Label connectionStatusLabel;

    @FXML
    private Label connectionTextLabel;

    private ClientRMI clientRMI;






    @FXML
    public void initialize() {


        clientRMI = ClientRMI.getInstance();

        // Try to connect to server
        connectToServer();

        // Add enter key handler
        passwordField.setOnAction(event -> handleLogin());
    }

    private void connectToServer() {
        // Run connection in background thread
        new Thread(() -> {
            boolean connected = clientRMI.connect();

            Platform.runLater(() -> {
                if (connected) {
                    updateConnectionStatus(true);
                    showStatus("Connected to server", "green");
                } else {
                    updateConnectionStatus(false);
                    showStatus("Cannot connect to server. Please check if server is running.", "red");
                }
            });
        }).start();
    }

    @FXML
    private void handleLogin() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        // Validate input
        if (username.isEmpty() || password.isEmpty()) {
            showStatus("Please enter username and password", "red");
            return;
        }

        if (!clientRMI.isConnected()) {
            showStatus("Not connected to server. Trying to reconnect...", "orange");
            connectToServer();
            return;
        }

        // Disable buttons during login
        setButtonsEnabled(false);
        showStatus("Logging in...", "blue");

        // Login in background thread
        new Thread(() -> {
            User user = clientRMI.login(username, password);

            Platform.runLater(() -> {
                setButtonsEnabled(true);

                if (user != null) {
                    showStatus("Login successful! Welcome " + user.getFullName(), "green");
                    LoggerUtil.info("Login successful for user: {}", username);

                    // Open chat window after a short delay
                    new Thread(() -> {
                        try {
                            Thread.sleep(500);
                            Platform.runLater(this::openChatWindow);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }).start();

                } else {
                    showStatus("Login failed! Invalid username or password.", "red");
                    passwordField.clear();
                }
            });
        }).start();
    }

    @FXML
    private void handleRegister() {
        if (!clientRMI.isConnected()) {
            showStatus("Not connected to server. Trying to reconnect...", "orange");
            connectToServer();
            return;
        }

        // Create registration dialog
        Dialog<User> dialog = new Dialog<>();
        dialog.setTitle("Register New Account");
        dialog.setHeaderText("Create your account");

        // Set the button types
        ButtonType registerButtonType = new ButtonType("Register", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(registerButtonType, ButtonType.CANCEL);

        // Create the registration form
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);

        TextField regUsername = new TextField();
        regUsername.setPromptText("Username");
        PasswordField regPassword = new PasswordField();
        regPassword.setPromptText("Password");
        PasswordField regConfirmPassword = new PasswordField();
        regConfirmPassword.setPromptText("Confirm Password");
        TextField regEmail = new TextField();
        regEmail.setPromptText("Email");
        TextField regFullName = new TextField();
        regFullName.setPromptText("Full Name");

        grid.add(new Label("Username:"), 0, 0);
        grid.add(regUsername, 1, 0);
        grid.add(new Label("Password:"), 0, 1);
        grid.add(regPassword, 1, 1);
        grid.add(new Label("Confirm Password:"), 0, 2);
        grid.add(regConfirmPassword, 1, 2);
        grid.add(new Label("Email:"), 0, 3);
        grid.add(regEmail, 1, 3);
        grid.add(new Label("Full Name:"), 0, 4);
        grid.add(regFullName, 1, 4);

        dialog.getDialogPane().setContent(grid);

        // Request focus on username field
        Platform.runLater(regUsername::requestFocus);

        // Convert result to User
        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == registerButtonType) {
                String username = regUsername.getText().trim();
                String password = regPassword.getText();
                String confirmPassword = regConfirmPassword.getText();
                String email = regEmail.getText().trim();
                String fullName = regFullName.getText().trim();

                // Validate
                if (username.isEmpty() || password.isEmpty() || email.isEmpty() || fullName.isEmpty()) {
                    showStatus("All fields are required!", "red");
                    return null;
                }

                if (!password.equals(confirmPassword)) {
                    showStatus("Passwords do not match!", "red");
                    return null;
                }

                if (password.length() < 6) {
                    showStatus("Password must be at least 6 characters!", "red");
                    return null;
                }

                User newUser = new User(username, email, fullName);

                // Register user
                setButtonsEnabled(false);
                showStatus("Registering...", "blue");

                boolean success = clientRMI.register(newUser, password);

                setButtonsEnabled(true);

                if (success) {
                    showStatus("Registration successful! You can now login.", "green");
                    usernameField.setText(username);
                    passwordField.clear();
                } else {
                    showStatus("Registration failed! Username or email might already exist.", "red");
                }

                return newUser;
            }
            return null;
        });

        dialog.showAndWait();
    }

    private void openChatWindow() {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/example/danbainoso/client/ui/chat.fxml"));
            Parent root = loader.load();

            Stage chatStage = new Stage();
            chatStage.setTitle("DanBaiNoSo Chat - " + clientRMI.getCurrentUser().getFullName());
            chatStage.setScene(new Scene(root, 900, 600));

            // Set primary stage for NotificationManager
            NotificationManager.getInstance().setPrimaryStage(chatStage);
            LoggerUtil.info("Primary stage set for NotificationManager");

            // Close login window
            Stage loginStage = (Stage) loginButton.getScene().getWindow();
            loginStage.close();

            chatStage.show();

            // Handle window close
            chatStage.setOnCloseRequest(event -> {
                clientRMI.logout();
                LoggerUtil.info("Chat window closed");
            });

        } catch (IOException e) {
            LoggerUtil.error("Error opening chat window", e);
            showStatus("Error opening chat window", "red");
        }
    }

    private void showStatus(String message, String color) {
        statusLabel.setText(message);
        statusLabel.setStyle("-fx-text-fill: " + color + "; -fx-font-weight: bold;");
        statusLabel.setVisible(true);

        // Hide status after 5 seconds
        new Thread(() -> {
            try {
                Thread.sleep(5000);
                Platform.runLater(() -> statusLabel.setVisible(false));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();
    }

    private void updateConnectionStatus(boolean connected) {
        if (connected) {
            connectionStatusLabel.setText("●");
            connectionStatusLabel.setStyle("-fx-text-fill: green; -fx-font-size: 16;");
            connectionTextLabel.setText("Connected");
        } else {
            connectionStatusLabel.setText("●");
            connectionStatusLabel.setStyle("-fx-text-fill: red; -fx-font-size: 16;");
            connectionTextLabel.setText("Disconnected");
        }
    }

    private void setButtonsEnabled(boolean enabled) {
        loginButton.setDisable(!enabled);
        registerButton.setDisable(!enabled);
    }
}