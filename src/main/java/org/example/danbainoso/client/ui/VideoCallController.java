package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.example.danbainoso.client.ClientRMI;
import org.example.danbainoso.client.MediaHandler;
import org.example.danbainoso.client.WebSocketClient;
import org.example.danbainoso.shared.VideoService;
import org.example.danbainoso.shared.models.CallRequest;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Timer;
import java.util.TimerTask;

public class VideoCallController {

    @FXML private ImageView localVideoView;
    @FXML private ImageView remoteVideoView;
    @FXML private Label remoteUserLabel;
    @FXML private Label callDurationLabel;
    @FXML private Label callStatusLabel;
    @FXML private Button muteButton;
    @FXML private Button cameraButton;
    @FXML private Button endCallButton;

    private ClientRMI clientRMI;
    private User currentUser;
    private User remoteUser;
    private VideoService videoService;
    private MediaHandler mediaHandler;
    private WebSocketClient webSocketClient;

    private CallRequest currentCall;
    private boolean isMuted = false;
    private boolean isCameraOn = true;
    private int callDuration = 0;
    private Timer durationTimer;


    private String websocketUrl = "ws://"+ Config.getHostConfig()+ ":8887";


    public void initialize() {

        clientRMI = ClientRMI.getInstance();
        currentUser = clientRMI.getCurrentUser();

        mediaHandler = new MediaHandler();
        mediaHandler.setLocalVideoView(localVideoView);
        mediaHandler.setRemoteVideoView(remoteVideoView);

        connectToVideoService();
    }

    public void initCall(User remoteUser, boolean isIncoming) {
        this.remoteUser = remoteUser;
        remoteUserLabel.setText(remoteUser.getFullName());

        if (!isIncoming) {
            startOutgoingCall();
        }
    }

    public void setCallId(int callId) {
        if (currentCall == null)
            currentCall = new CallRequest();

        currentCall.setCallId(callId);
        currentCall.setCallerId(remoteUser.getUserId());
        currentCall.setReceiverId(currentUser.getUserId());

        LoggerUtil.info("VideoCallController init with callId = {}", callId);

        acceptIncomingCall();
    }

    private void connectToVideoService() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getHostConfig(), 1099);
            videoService = (VideoService) registry.lookup("VideoService");
            LoggerUtil.info("Connected to VideoService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to VideoService", e);
            showError("Failed to connect to video service");
        }
    }

    private void connectWebSocketForVideo() {
        try {
            webSocketClient = new WebSocketClient(websocketUrl);

            final boolean[] registered = {false};

            // ⭐ Set message handler to handle multiple message types
            webSocketClient.setMessageHandler(msg -> {
                String type = (String) msg.get("type");

                LoggerUtil.debug("📩 Video WS received: {}", type);

                switch (type) {
                    case "video_registered":
                        registered[0] = true;
                        LoggerUtil.info("✓ Video registration confirmed");
                        break;

                    case "call_ended":
                        // ⭐ Other user ended the call
                        handleRemoteCallEnded(msg);
                        break;

                    case "call_rejected":
                        // ⭐ Other user rejected the call
                        handleCallRejected(msg);
                        break;

                    default:
                        LoggerUtil.debug("Video WS message: {}", type);
                }
            });

            webSocketClient.connect();

            // Wait for connection
            int wait = 0;
            while (!webSocketClient.isOpen() && wait < 20) {
                Thread.sleep(100);
                wait++;
            }

            if (!webSocketClient.isOpen()) {
                showError("WebSocket connection failed");
                return;
            }

            // Register for video call
            webSocketClient.registerForVideoCall(
                    currentUser.getUserId(),
                    currentCall.getCallId(),
                    remoteUser.getUserId()
            );

            // Wait for registration confirmation
            wait = 0;
            while (!registered[0] && wait < 30) {
                Thread.sleep(100);
                wait++;
            }

            if (!registered[0]) {
                LoggerUtil.warn("Video registration timeout, but continuing...");
            }

            mediaHandler.setWebSocketClient(webSocketClient);

        } catch (Exception e) {
            LoggerUtil.error("WebSocket connect failed", e);
            showError("Failed to connect WebSocket: " + e.getMessage());
        }
    }

    private void handleRemoteCallEnded(java.util.Map<String, Object> data) {
        try {
            int callId = ((Double) data.get("callId")).intValue();
            int duration = ((Double) data.getOrDefault("duration", 0.0)).intValue();
            String reason = (String) data.getOrDefault("reason", "Call ended");

            LoggerUtil.info("📞 Remote user ended call: {} - {}", callId, reason);

            Platform.runLater(() -> {
                // Stop timer
                if (durationTimer != null) {
                    durationTimer.cancel();
                }

                // Cleanup media
                mediaHandler.cleanup();

                // Close WebSocket
                if (webSocketClient != null && webSocketClient.isOpen()) {
                    webSocketClient.close();
                }

                // Format duration for display
                String durationStr;
                if (duration > 0) {
                    int h = duration / 3600;
                    int m = (duration % 3600) / 60;
                    int s = duration % 60;
                    durationStr = h > 0
                            ? String.format("%02d:%02d:%02d", h, m, s)
                            : String.format("%02d:%02d", m, s);
                } else {
                    durationStr = callDurationLabel.getText();
                }

                // Show notification
                Alert alert = new Alert(Alert.AlertType.INFORMATION);
                alert.setTitle("Call Ended");
                alert.setHeaderText(remoteUser.getFullName() + " ended the call");
                alert.setContentText("Duration: " + durationStr);
                alert.showAndWait();

                // Close window
                closeWindow();
            });

        } catch (Exception e) {
            LoggerUtil.error("Error handling remote call ended", e);
        }
    }

    /**
     * ⭐ Handle when remote user rejects the call (during ringing)
     */
    private void handleCallRejected(java.util.Map<String, Object> data) {
        try {
            int callId = ((Double) data.get("callId")).intValue();
            String reason = (String) data.getOrDefault("reason", "Call rejected");

            LoggerUtil.info("📞 Call rejected: {} - {}", callId, reason);

            Platform.runLater(() -> {
                // Cleanup
                if (durationTimer != null) {
                    durationTimer.cancel();
                }

                mediaHandler.cleanup();

                if (webSocketClient != null && webSocketClient.isOpen()) {
                    webSocketClient.close();
                }

                // Show notification
                Alert alert = new Alert(Alert.AlertType.WARNING);
                alert.setTitle("Call Rejected");
                alert.setHeaderText(remoteUser.getFullName() + " declined the call");
                alert.setContentText(reason);
                alert.showAndWait();

                // Close window
                closeWindow();
            });

        } catch (Exception e) {
            LoggerUtil.error("Error handling call rejected", e);
        }
    }

    private void startOutgoingCall() {
        callStatusLabel.setText("Calling...");

        new Thread(() -> {
            try {
                currentCall = videoService.initiateCall(
                        currentUser.getUserId(),
                        remoteUser.getUserId(),
                        CallRequest.CallType.VIDEO
                );

                if (currentCall == null || currentCall.getCallId() <= 0) {
                    Platform.runLater(() -> {
                        showError("Failed to initiate call");
                        closeWindow();
                    });
                    return;
                }

                connectWebSocketForVideo();

                Platform.runLater(() -> {
                    mediaHandler.startCapture();
                    callStatusLabel.setText("Ringing...");
                });

                boolean accepted = waitForCallAcceptance(currentCall.getCallId(), 30);

                Platform.runLater(() -> {
                    if (accepted) {
                        callStatusLabel.setText("Connected");
                        startCall();
                    } else {
                        callStatusLabel.setText("No Answer");
                        showNoAnswerDialog();
                    }
                });

            } catch (Exception e) {
                LoggerUtil.error("Outgoing call error", e);
                Platform.runLater(() -> {
                    showError("Call error: " + e.getMessage());
                    closeWindow();
                });
            }
        }).start();
    }

    private boolean waitForCallAcceptance(int callId, int timeoutSeconds) {
        try {
            int loops = timeoutSeconds * 2;
            for (int i = 0; i < loops; i++) {
                Thread.sleep(500);

                CallRequest callInfo = videoService.getCallById(callId);
                if (callInfo == null) return false;

                switch (callInfo.getStatus()) {
                    case ACCEPTED:
                        Thread.sleep(2000);
                        return true;
                    case REJECTED:
                    case FAILED:
                    case COMPLETED:
                        return false;
                }
            }

            videoService.rejectCall(callId);
            return false;

        } catch (Exception e) {
            return false;
        }
    }

    private void acceptIncomingCall() {
        callStatusLabel.setText("Accepting...");

        new Thread(() -> {
            try {
                boolean ok = videoService.acceptCall(currentCall.getCallId());

                if (!ok) {
                    Platform.runLater(() -> {
                        showError("Cannot accept call");
                        closeWindow();
                    });
                    return;
                }

                connectWebSocketForVideo();

                Platform.runLater(() -> {
                    mediaHandler.startCapture();
                    callStatusLabel.setText("Connected");
                    startCall();
                });

            } catch (Exception e) {
                LoggerUtil.error("Error accepting", e);
                Platform.runLater(() -> {
                    showError("Error: " + e.getMessage());
                    closeWindow();
                });
            }
        }).start();
    }


    private void showNoAnswerDialog() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("No Answer");
        alert.setHeaderText(remoteUser.getFullName() + " didn't answer.");
        alert.setContentText("Try again later.");
        alert.showAndWait();
        closeWindow();
    }

    private void startCall() {
        callStatusLabel.setText("Connected");

        if (!mediaHandler.isCapturing())
            mediaHandler.startCapture();

        mediaHandler.stopStreaming();
        try { Thread.sleep(300); } catch (InterruptedException ignored) {}

        mediaHandler.startStreaming();

        startDurationTimer();
    }

    private void startDurationTimer() {
        callDuration = 0;
        durationTimer = new Timer(true);
        durationTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                callDuration++;
                Platform.runLater(() -> updateDurationLabel());
            }
        }, 1000, 1000);
    }

    private void updateDurationLabel() {
        int h = callDuration / 3600;
        int m = (callDuration % 3600) / 60;
        int s = callDuration % 60;

        if (h > 0)
            callDurationLabel.setText(String.format("%02d:%02d:%02d", h, m, s));
        else
            callDurationLabel.setText(String.format("%02d:%02d", m, s));
    }

    @FXML
    private void handleMute() {
        isMuted = !isMuted;

        if (isMuted) {
            muteButton.setText("MUTED");
            muteButton.setStyle(
                    "-fx-background-color: #f44336; " + // Red when muted
                            "-fx-text-fill: white; " +
                            "-fx-font-size: 12; " +
                            "-fx-font-weight: bold; " +
                            "-fx-pref-width: 70; " +
                            "-fx-pref-height: 70; " +
                            "-fx-background-radius: 35; " +
                            "-fx-cursor: hand;"
            );
        } else {
            muteButton.setText("MIC");
            muteButton.setStyle(
                    "-fx-background-color: #424242; " + // Gray when active
                            "-fx-text-fill: white; " +
                            "-fx-font-size: 12; " +
                            "-fx-font-weight: bold; " +
                            "-fx-pref-width: 70; " +
                            "-fx-pref-height: 70; " +
                            "-fx-background-radius: 35; " +
                            "-fx-cursor: hand;"
            );
        }

        LoggerUtil.info("Microphone " + (isMuted ? "muted" : "unmuted"));
        callStatusLabel.setText(isMuted ? "Microphone muted" : "Connected");

        // Reset status after 2 seconds
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> callStatusLabel.setText("Connected"));
            }
        }, 2000);
    }

    @FXML
    private void handleCamera() {
        isCameraOn = !isCameraOn;

        if (isCameraOn) {
            cameraButton.setText("CAM");
            cameraButton.setStyle(
                    "-fx-background-color: #424242; " +
                            "-fx-text-fill: white; " +
                            "-fx-font-size: 12; " +
                            "-fx-font-weight: bold; " +
                            "-fx-pref-width: 70; " +
                            "-fx-pref-height: 70; " +
                            "-fx-background-radius: 35; " +
                            "-fx-cursor: hand;"
            );
            mediaHandler.startCapture();
            callStatusLabel.setText("Camera on");
        } else {
            cameraButton.setText("CAM OFF");
            cameraButton.setStyle(
                    "-fx-background-color: #f44336; " +
                            "-fx-text-fill: white; " +
                            "-fx-font-size: 11; " +
                            "-fx-font-weight: bold; " +
                            "-fx-pref-width: 70; " +
                            "-fx-pref-height: 70; " +
                            "-fx-background-radius: 35; " +
                            "-fx-cursor: hand;"
            );
            mediaHandler.stopCapture();
            localVideoView.setImage(null);
            callStatusLabel.setText("Camera off");
        }

        LoggerUtil.info("Camera " + (isCameraOn ? "enabled" : "disabled"));

        // Reset status after 2 seconds
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> callStatusLabel.setText("Connected"));
            }
        }, 2000);
    }


    @FXML
    private void handleEndCall() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("End Call");
        confirm.setHeaderText("End call with " + remoteUser.getFullName() + "?");
        confirm.setContentText("Duration: " + callDurationLabel.getText());

        confirm.showAndWait().ifPresent(res -> {
            if (res == javafx.scene.control.ButtonType.OK)
                endCall();
        });
    }

    private void endCall() {
        LoggerUtil.info("🔴 Ending call...");

        // 1. Stop timer
        if (durationTimer != null) {
            durationTimer.cancel();
        }

        // 2. Stop media NHƯNG GIỮ WEBSOCKET MỞ
        mediaHandler.stopStreaming();
        mediaHandler.stopCapture();

        // 3. GỌI SERVER ĐỂ END CALL (server sẽ broadcast message)
        if (currentCall != null) {
            new Thread(() -> {
                try {
                    LoggerUtil.info("📞 Calling server endCall for callId: {}", currentCall.getCallId());
                    boolean success = videoService.endCall(currentCall.getCallId(), callDuration);

                    if (success) {
                        LoggerUtil.info("✓ Server confirmed call ended");

                        // ⭐ Đợi 500ms để đảm bảo message được gửi
                        Thread.sleep(500);
                    } else {
                        LoggerUtil.warn("⚠ Server endCall failed");
                    }

                } catch (Exception e) {
                    LoggerUtil.error("❌ Error calling server endCall", e);
                } finally {
                    // 4. SAU ĐÓ MỚI CLEANUP WEBSOCKET VÀ ĐÓNG WINDOW
                    Platform.runLater(() -> {
                        completeCleanup();
                    });
                }
            }).start();
        } else {
            // Nếu không có currentCall, cleanup luôn
            completeCleanup();
        }
    }


    private void completeCleanup() {
        // Cleanup media completely
        mediaHandler.cleanup();

        // Close WebSocket
        if (webSocketClient != null && webSocketClient.isOpen()) {
            webSocketClient.close();
        }

        // Show dialog
        Alert ok = new Alert(Alert.AlertType.INFORMATION);
        ok.setTitle("Call Ended");
        ok.setHeaderText("Call with " + remoteUser.getFullName());
        ok.setContentText("Duration: " + callDurationLabel.getText());
        ok.showAndWait();

        // Close window
        closeWindow();
    }
    private void showError(String msg) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.setTitle("Error");
        a.setHeaderText("Video Call Error");
        a.setContentText(msg);
        a.showAndWait();
    }

    private void closeWindow() {
        Stage st = (Stage) endCallButton.getScene().getWindow();
        st.close();
    }

    @FXML
    private void handleSettings() {
        // Create settings dialog
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Call Settings");
        dialog.setHeaderText("Video Call Settings");

        // Create content
        VBox content = new VBox(15);
        content.setPadding(new Insets(20));
        content.setStyle("-fx-background-color: white;");

        // Video quality section
        Label videoQualityLabel = new Label("Video Quality:");
        videoQualityLabel.setStyle("-fx-font-weight: bold;");

        ComboBox<String> qualityCombo = new ComboBox<>();
        qualityCombo.getItems().addAll("High (720p)", "Medium (480p)", "Low (360p)");
        qualityCombo.setValue("Medium (480p)");
        qualityCombo.setPrefWidth(200);

        // Audio device section
        Label audioLabel = new Label("Audio Device:");
        audioLabel.setStyle("-fx-font-weight: bold;");

        ComboBox<String> audioCombo = new ComboBox<>();
        audioCombo.getItems().addAll("Default Microphone", "External Microphone", "Headset");
        audioCombo.setValue("Default Microphone");
        audioCombo.setPrefWidth(200);

        // Video device section
        Label videoLabel = new Label("Video Device:");
        videoLabel.setStyle("-fx-font-weight: bold;");

        ComboBox<String> videoCombo = new ComboBox<>();
        videoCombo.getItems().addAll("Default Camera", "External Camera", "Virtual Camera");
        videoCombo.setValue("Default Camera");
        videoCombo.setPrefWidth(200);

        // Echo cancellation
        CheckBox echoCancelBox = new CheckBox("Echo Cancellation");
        echoCancelBox.setSelected(true);

        // Noise suppression
        CheckBox noiseSuppressionBox = new CheckBox("Noise Suppression");
        noiseSuppressionBox.setSelected(true);

        // Add all controls
        content.getChildren().addAll(
                videoQualityLabel, qualityCombo,
                new Separator(),
                audioLabel, audioCombo,
                new Separator(),
                videoLabel, videoCombo,
                new Separator(),
                echoCancelBox,
                noiseSuppressionBox
        );

        dialog.getDialogPane().setContent(content);

        // Add buttons
        ButtonType applyButton = new ButtonType("Apply", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(applyButton, ButtonType.CANCEL);

        // Show dialog and handle result
        dialog.showAndWait().ifPresent(response -> {
            if (response == applyButton) {
                // Apply settings
                String selectedQuality = qualityCombo.getValue();
                String selectedAudio = audioCombo.getValue();
                String selectedVideo = videoCombo.getValue();
                boolean echoCancel = echoCancelBox.isSelected();
                boolean noiseSuppression = noiseSuppressionBox.isSelected();

                // Log settings changes
                LoggerUtil.info("Settings updated - Quality: {}, Audio: {}, Video: {}, Echo: {}, Noise: {}",
                        selectedQuality, selectedAudio, selectedVideo, echoCancel, noiseSuppression);

                // TODO: Apply these settings to the actual video call
                // This would involve updating the WebRTC configuration

                // Show confirmation
                Platform.runLater(() -> {
                    if (callStatusLabel != null) {
                        callStatusLabel.setText("Settings updated");
                        new Timer().schedule(new TimerTask() {
                            @Override
                            public void run() {
                                Platform.runLater(() -> callStatusLabel.setText("Connected"));
                            }
                        }, 2000);
                    }
                });
            }
        });
    }
}
