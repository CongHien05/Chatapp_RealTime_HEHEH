package org.example.danbainoso.client;

import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.stage.Popup;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.example.danbainoso.utils.LoggerUtil;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * System for showing desktop notifications
 * Supports: Message notifications, Call notifications, System alerts
 */
public class NotificationManager {

    private static NotificationManager instance;
    private Stage primaryStage;
    private MediaPlayer notificationSound;
    private MediaPlayer callSound;
    private boolean soundEnabled = true;

    private NotificationManager() {
        LoggerUtil.info("NotificationManager initialized");
    }

    public static NotificationManager getInstance() {
        if (instance == null) {
            instance = new NotificationManager();
        }
        return instance;
    }

    /**
     * Set primary stage for positioning notifications
     */
    public void setPrimaryStage(Stage stage) {
        this.primaryStage = stage;
    }

    /**
     * Enable/disable notification sounds
     */
    public void setSoundEnabled(boolean enabled) {
        this.soundEnabled = enabled;
    }

    /**
     * Show new message notification
     */
    public void showMessageNotification(String senderName, String messagePreview) {
        Platform.runLater(() -> {
            showPopup(
                    "💬 New Message",
                    senderName,
                    messagePreview,
                    5000,
                    () -> playNotificationSound()
            );
        });
    }

    /**
     * Show incoming call notification with accept/reject
     */
    public void showIncomingCallNotification(
            String callerName,
            int callId,
            Consumer<Boolean> onResponse) {

        Platform.runLater(() -> {
            playCallSound();

            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle("Incoming Video Call");
            alert.setHeaderText("📹 " + callerName + " is calling...");
            alert.setContentText("Do you want to answer?");

            ButtonType acceptButton = new ButtonType("Accept");
            ButtonType rejectButton = new ButtonType("Reject");

            alert.getButtonTypes().setAll(acceptButton, rejectButton);

            // Style the dialog
            alert.getDialogPane().setStyle(
                    "-fx-background-color: #2196F3; " +
                            "-fx-font-size: 14px;"
            );

            Optional<ButtonType> result = alert.showAndWait();

            stopCallSound();

            if (result.isPresent()) {
                if (result.get() == acceptButton) {
                    onResponse.accept(true);
                } else {
                    onResponse.accept(false);
                }
            } else {
                onResponse.accept(false);
            }
        });
    }

    /**
     * Show group message notification
     */
    public void showGroupNotification(String groupName, String senderName, String messagePreview) {
        Platform.runLater(() -> {
            showPopup(
                    "👥 " + groupName,
                    senderName,
                    messagePreview,
                    5000,
                    () -> playNotificationSound()
            );
        });
    }

    /**
     * Show file transfer notification
     */
    public void showFileNotification(String senderName, String fileName, long fileSize) {
        Platform.runLater(() -> {
            String formattedSize = formatFileSize(fileSize);
            showPopup(
                    "📎 File Received",
                    senderName + " sent you a file",
                    fileName + " (" + formattedSize + ")",
                    7000,
                    () -> playNotificationSound()
            );
        });
    }

    /**
     * Show user status notification
     */
    public void showStatusNotification(String username, boolean isOnline) {
        Platform.runLater(() -> {
            String status = isOnline ? "came online" : "went offline";
            String icon = isOnline ? "🟢" : "⚫";

            showPopup(
                    icon + " Status Update",
                    username,
                    status,
                    3000,
                    null
            );
        });
    }

    /**
     * Show system notification (error, warning, info)
     */
    public void showSystemNotification(String title, String message, NotificationType type) {
        Platform.runLater(() -> {
            String icon = switch (type) {
                case ERROR -> "❌";
                case WARNING -> "⚠️";
                case INFO -> "ℹ️";
                case SUCCESS -> "✅";
            };

            showPopup(
                    icon + " " + title,
                    "",
                    message,
                    4000,
                    null
            );
        });
    }

    /**
     * Show popup notification
     */
    private void showPopup(
            String title,
            String subtitle,
            String content,
            int durationMs,
            Runnable onShow) {

        if (primaryStage == null) {
            LoggerUtil.warn("Primary stage not set, cannot show popup");
            return;
        }

        Popup popup = new Popup();

        // Create notification content
        VBox box = new VBox(5);
        box.setStyle(
                "-fx-background-color: white; " +
                        "-fx-background-radius: 10; " +
                        "-fx-padding: 15; " +
                        "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.3), 10, 0, 0, 2); " +
                        "-fx-min-width: 300; " +
                        "-fx-max-width: 350;"
        );

        // Title
        Label titleLabel = new Label(title);
        titleLabel.setStyle(
                "-fx-font-weight: bold; " +
                        "-fx-font-size: 14px; " +
                        "-fx-text-fill: #333;"
        );

        box.getChildren().add(titleLabel);

        // Subtitle
        if (!subtitle.isEmpty()) {
            Label subtitleLabel = new Label(subtitle);
            subtitleLabel.setStyle(
                    "-fx-font-size: 13px; " +
                            "-fx-text-fill: #2196F3; " +
                            "-fx-font-weight: bold;"
            );
            box.getChildren().add(subtitleLabel);
        }

        // Content
        Label contentLabel = new Label(content);
        contentLabel.setWrapText(true);
        contentLabel.setStyle(
                "-fx-font-size: 12px; " +
                        "-fx-text-fill: #666;"
        );
        box.getChildren().add(contentLabel);

        popup.getContent().add(box);

        // Position at top-right corner
        double x = primaryStage.getX() + primaryStage.getWidth() - 370;
        double y = primaryStage.getY() + 20;

        popup.show(primaryStage, x, y);

        // Play sound
        if (onShow != null) {
            onShow.run();
        }

        // Auto-hide after duration
        new Thread(() -> {
            try {
                Thread.sleep(durationMs);
                Platform.runLater(popup::hide);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }).start();

        // Click to dismiss
        box.setOnMouseClicked(event -> popup.hide());
    }

    /**
     * Play notification sound
     */
    private void playNotificationSound() {
        if (!soundEnabled) return;

        try {
            // Use a simple beep sound (you can replace with custom sound file)
            java.awt.Toolkit.getDefaultToolkit().beep();
        } catch (Exception e) {
            LoggerUtil.error("Error playing notification sound", e);
        }
    }

    /**
     * Play incoming call sound (ringtone)
     */
    private void playCallSound() {
        if (!soundEnabled) return;

        try {
            // Play beep repeatedly for incoming call
            new Thread(() -> {
                for (int i = 0; i < 5; i++) {
                    try {
                        java.awt.Toolkit.getDefaultToolkit().beep();
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            }).start();
        } catch (Exception e) {
            LoggerUtil.error("Error playing call sound", e);
        }
    }

    /**
     * Stop call sound
     */
    private void stopCallSound() {
        // In real implementation, stop the ringtone MediaPlayer
    }

    /**
     * Format file size
     */
    private String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        } else if (bytes < 1024 * 1024 * 1024) {
            return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        } else {
            return String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
    }

    public enum NotificationType {
        INFO, SUCCESS, WARNING, ERROR
    }
}