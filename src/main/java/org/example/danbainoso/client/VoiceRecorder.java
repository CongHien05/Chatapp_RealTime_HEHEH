package org.example.danbainoso.client;

import javafx.application.Platform;
import org.example.danbainoso.utils.LoggerUtil;

import javax.sound.sampled.*;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

/**
 * Voice message recorder using Java Sound API
 */
public class VoiceRecorder {

    private TargetDataLine targetLine;
    private AudioFormat audioFormat;
    private boolean isRecording = false;
    private Thread recordThread;
    private ByteArrayOutputStream audioStream;

    private Consumer<byte[]> onRecordingComplete;
    private Consumer<Integer> onDurationUpdate;

    private long startTime;
    private int maxDuration = 60; // Max 60 seconds

    public VoiceRecorder() {
        // CD quality: 44.1kHz, 16-bit, stereo
        audioFormat = new AudioFormat(
                44100.0f,  // Sample rate
                16,        // Sample size in bits
                2,         // Channels (stereo)
                true,      // Signed
                false      // Little endian
        );
    }

    /**
     * Set callback for when recording is complete
     */
    public void setOnRecordingComplete(Consumer<byte[]> callback) {
        this.onRecordingComplete = callback;
    }

    /**
     * Set callback for duration updates
     */
    public void setOnDurationUpdate(Consumer<Integer> callback) {
        this.onDurationUpdate = callback;
    }

    /**
     * Set maximum recording duration in seconds
     */
    public void setMaxDuration(int seconds) {
        this.maxDuration = seconds;
    }

    /**
     * Start recording
     */
    public boolean startRecording() {
        if (isRecording) {
            LoggerUtil.warn("Already recording");
            return false;
        }

        try {
            // Get microphone
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, audioFormat);

            if (!AudioSystem.isLineSupported(info)) {
                LoggerUtil.error("Microphone not supported");
                return false;
            }

            targetLine = (TargetDataLine) AudioSystem.getLine(info);
            targetLine.open(audioFormat);
            targetLine.start();

            audioStream = new ByteArrayOutputStream();
            isRecording = true;
            startTime = System.currentTimeMillis();

            // Start recording thread
            recordThread = new Thread(this::recordLoop, "VoiceRecorder");
            recordThread.start();

            LoggerUtil.info("Voice recording started");
            return true;

        } catch (LineUnavailableException e) {
            LoggerUtil.error("Failed to start recording", e);
            return false;
        }
    }

    /**
     * Stop recording
     */
    public void stopRecording() {
        if (!isRecording) {
            return;
        }

        isRecording = false;

        if (targetLine != null) {
            targetLine.stop();
            targetLine.close();
        }

        if (recordThread != null) {
            recordThread.interrupt();
        }

        // Get recorded audio
        byte[] audioData = audioStream.toByteArray();

        LoggerUtil.info("Voice recording stopped. Size: {} bytes", audioData.length);

        // Callback
        if (onRecordingComplete != null) {
            Platform.runLater(() -> onRecordingComplete.accept(audioData));
        }
    }

    /**
     * Recording loop
     */
    private void recordLoop() {
        byte[] buffer = new byte[4096];

        while (isRecording) {
            try {
                // Read from microphone
                int bytesRead = targetLine.read(buffer, 0, buffer.length);

                if (bytesRead > 0) {
                    audioStream.write(buffer, 0, bytesRead);
                }

                // Update duration
                int duration = getDuration();
                if (onDurationUpdate != null) {
                    Platform.runLater(() -> onDurationUpdate.accept(duration));
                }

                // Stop if max duration reached
                if (duration >= maxDuration) {
                    LoggerUtil.info("Max duration reached, stopping recording");
                    Platform.runLater(this::stopRecording);
                    break;
                }

            } catch (Exception e) {
                if (isRecording) {
                    LoggerUtil.error("Error during recording", e);
                }
                break;
            }
        }
    }

    /**
     * Get current recording duration in seconds
     */
    public int getDuration() {
        if (!isRecording) return 0;
        return (int) ((System.currentTimeMillis() - startTime) / 1000);
    }

    /**
     * Save audio data to WAV file
     */
    public void saveToFile(byte[] audioData, File outputFile) throws IOException {
        try {
            // Create audio input stream
            byte[] audioBytes = audioData;
            AudioInputStream audioInputStream = new AudioInputStream(
                    new java.io.ByteArrayInputStream(audioBytes),
                    audioFormat,
                    audioBytes.length / audioFormat.getFrameSize()
            );

            // Write to file
            AudioSystem.write(
                    audioInputStream,
                    AudioFileFormat.Type.WAVE,
                    outputFile
            );

            LoggerUtil.info("Audio saved to: {}", outputFile.getAbsolutePath());

        } catch (Exception e) {
            LoggerUtil.error("Error saving audio file", e);
            throw new IOException("Failed to save audio", e);
        }
    }

    /**
     * Check if microphone is available
     */
    public static boolean isMicrophoneAvailable() {
        AudioFormat format = new AudioFormat(44100.0f, 16, 2, true, false);
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        return AudioSystem.isLineSupported(info);
    }

    /**
     * Check if currently recording
     */
    public boolean isRecording() {
        return isRecording;
    }
}

