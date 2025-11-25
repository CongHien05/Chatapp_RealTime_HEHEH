package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.example.danbainoso.client.VoiceRecorder;
import org.example.danbainoso.utils.LoggerUtil;

import java.util.function.Consumer;

/**
 * Dialog for recording voice messages
 */
public class VoiceRecorderDialog extends Stage {

    private VoiceRecorder recorder;
    private Label durationLabel;
    private Label statusLabel;
    private Button recordButton;
    private Button stopButton;
    private Button cancelButton;

    private Consumer<byte[]> onRecordingComplete;
    private boolean recordingCompleted = false;

    public VoiceRecorderDialog() {
        recorder = new VoiceRecorder();
        recorder.setMaxDuration(60); // 60 seconds max

        initUI();
        setupRecorder();
    }

    private void initUI() {
        setTitle("Record Voice Message");
        initModality(Modality.APPLICATION_MODAL);
        setResizable(false);

        VBox root = new VBox(20);
        root.setPadding(new Insets(30));
        root.setAlignment(Pos.CENTER);
        root.setPrefWidth(350);
        root.setStyle("-fx-background-color: #f5f5f5;");

        // Microphone icon
        Label micIcon = new Label("🎤");
        micIcon.setStyle("-fx-font-size: 64px;");

        // Status
        statusLabel = new Label("Ready to record");
        statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #666;");

        // Duration
        durationLabel = new Label("0:00");
        durationLabel.setStyle(
                "-fx-font-size: 32px; " +
                        "-fx-font-weight: bold; " +
                        "-fx-text-fill: #333;"
        );

        // Buttons
        recordButton = new Button("🔴 Start Recording");
        recordButton.setStyle(
                "-fx-background-color: #f44336; " +
                        "-fx-text-fill: white; " +
                        "-fx-font-size: 14px; " +
                        "-fx-font-weight: bold; " +
                        "-fx-padding: 12 24; " +
                        "-fx-background-radius: 25;"
        );
        recordButton.setOnAction(e -> startRecording());

        stopButton = new Button("⏹️ Stop & Send");
        stopButton.setStyle(
                "-fx-background-color: #4CAF50; " +
                        "-fx-text-fill: white; " +
                        "-fx-font-size: 14px; " +
                        "-fx-font-weight: bold; " +
                        "-fx-padding: 12 24; " +
                        "-fx-background-radius: 25;"
        );
        stopButton.setVisible(false);
        stopButton.setOnAction(e -> stopRecording());

        cancelButton = new Button("Cancel");
        cancelButton.setOnAction(e -> cancel());

        root.getChildren().addAll(
                micIcon,
                statusLabel,
                durationLabel,
                recordButton,
                stopButton,
                cancelButton
        );

        Scene scene = new Scene(root);
        setScene(scene);

        // Handle window close
        setOnCloseRequest(e -> {
            if (recorder.isRecording()) {
                recorder.stopRecording();
            }
        });
    }

    private void setupRecorder() {
        // Update duration
        recorder.setOnDurationUpdate(duration -> {
            int minutes = duration / 60;
            int seconds = duration % 60;
            String timeStr = String.format("%d:%02d", minutes, seconds);
            durationLabel.setText(timeStr);
        });

        // Recording complete
        recorder.setOnRecordingComplete(audioData -> {
            recordingCompleted = true;

            if (onRecordingComplete != null) {
                onRecordingComplete.accept(audioData);
            }

            statusLabel.setText("✓ Recording saved!");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: green; -fx-font-weight: bold;");

            // Auto-close after 1 second
            new Thread(() -> {
                try {
                    Thread.sleep(1000);
                    Platform.runLater(this::close);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }).start();
        });
    }

    private void startRecording() {
        if (!VoiceRecorder.isMicrophoneAvailable()) {
            statusLabel.setText("❌ Microphone not available");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: red;");
            return;
        }

        boolean success = recorder.startRecording();

        if (success) {
            recordButton.setVisible(false);
            stopButton.setVisible(true);
            statusLabel.setText("🔴 Recording...");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: red; -fx-font-weight: bold;");

            LoggerUtil.info("Voice recording started");
        } else {
            statusLabel.setText("❌ Failed to start recording");
            statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: red;");
        }
    }

    private void stopRecording() {
        recorder.stopRecording();

        stopButton.setDisable(true);
        statusLabel.setText("Processing...");
        statusLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #2196F3;");
    }

    private void cancel() {
        if (recorder.isRecording()) {
            recorder.stopRecording();
        }

        recordingCompleted = false;
        close();
    }

    public void setOnRecordingComplete(Consumer<byte[]> callback) {
        this.onRecordingComplete = callback;
    }

    public boolean isRecordingCompleted() {
        return recordingCompleted;
    }
}