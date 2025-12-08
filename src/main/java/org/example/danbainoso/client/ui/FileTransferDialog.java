package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.example.danbainoso.client.ClientRMI;
import org.example.danbainoso.shared.FileService;
import org.example.danbainoso.shared.models.FileTransfer;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.File;
import java.nio.file.Files;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/**
 * Dialog for file upload with progress tracking - FIXED VERSION
 */
public class FileTransferDialog extends Stage {

    private FileService fileService;
    private ClientRMI clientRMI;
    private int receiverId;
    private Integer groupId;

    private Label statusLabel;
    private ProgressBar progressBar;
    private Label progressLabel;
    private Button cancelButton;

    private volatile boolean cancelled = false;
    private static final int MAX_RETRIES = 3;
    private static final int CHUNK_SIZE = 1024 * 1024; // 1MB

    public FileTransferDialog(int receiverId, Integer groupId) {
        this.receiverId = receiverId;
        this.groupId = groupId;
        this.clientRMI = ClientRMI.getInstance();

        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            fileService = (FileService) registry.lookup("FileService");
            LoggerUtil.info("✓ Connected to FileService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to FileService", e);
        }

        initUI();
    }

    private void initUI() {
        setTitle("Send File");
        initModality(Modality.APPLICATION_MODAL);
        setResizable(false);

        VBox root = new VBox(15);
        root.setPadding(new Insets(20));
        root.setAlignment(Pos.CENTER);
        root.setPrefWidth(400);

        // Title
        Label titleLabel = new Label("📎 Send File");
        titleLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");

        // File selection button
        Button selectButton = new Button("Choose File");
        selectButton.setStyle(
                "-fx-background-color: #2196F3; " +
                        "-fx-text-fill: white; " +
                        "-fx-font-size: 14px; " +
                        "-fx-padding: 10 20;"
        );
        selectButton.setOnAction(e -> selectAndUploadFile());

        // Status
        statusLabel = new Label("Click 'Choose File' to select a file");
        statusLabel.setWrapText(true);
        statusLabel.setStyle("-fx-text-fill: #666;");

        // Progress bar
        progressBar = new ProgressBar(0);
        progressBar.setPrefWidth(350);
        progressBar.setVisible(false);

        // Progress label
        progressLabel = new Label("0%");
        progressLabel.setVisible(false);

        // Cancel button
        cancelButton = new Button("Cancel");
        cancelButton.setOnAction(e -> cancelUpload());
        cancelButton.setVisible(false);

        root.getChildren().addAll(
                titleLabel,
                selectButton,
                statusLabel,
                progressBar,
                progressLabel,
                cancelButton
        );

        Scene scene = new Scene(root);
        setScene(scene);
    }

    private void selectAndUploadFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select File to Send");

        // Add filters
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("All Files", "*.*"),
                new FileChooser.ExtensionFilter("Images", "*.jpg", "*.png", "*.gif"),
                new FileChooser.ExtensionFilter("Documents", "*.pdf", "*.doc", "*.docx"),
                new FileChooser.ExtensionFilter("Videos", "*.mp4", "*.avi", "*.mov")
        );

        File file = fileChooser.showOpenDialog(this);

        if (file != null) {
            uploadFile(file);
        }
    }

    private void uploadFile(File file) {
        if (fileService == null) {
            showError("Not connected to file service");
            return;
        }

        // Validate file size (max 100MB)
        long maxSize = 100 * 1024 * 1024; // 100MB
        if (file.length() > maxSize) {
            showError("File too large! Maximum size is 100MB");
            return;
        }

        statusLabel.setText("Uploading: " + file.getName());
        progressBar.setVisible(true);
        progressLabel.setVisible(true);
        cancelButton.setVisible(true);

        // Upload in background thread
        new Thread(() -> uploadFileChunked(file)).start();
    }

    private void uploadFileChunked(File file) {
        FileTransfer fileTransfer = null;

        try {
            // Read file data
            byte[] fileData = Files.readAllBytes(file.toPath());

            // Determine file type
            String fileType = Files.probeContentType(file.toPath());
            if (fileType == null) {
                fileType = "application/octet-stream";
            }

            // ⭐ Create FileTransfer object with proper constructor
            fileTransfer = new FileTransfer(
                    clientRMI.getCurrentUser().getUserId(),
                    file.getName(),
                    fileType,
                    fileData.length
            );

            // Set receiver or group
            if (groupId != null) {
                fileTransfer.setGroupId(groupId);
            } else {
                fileTransfer.setReceiverId(receiverId);
            }

            LoggerUtil.info("📤 Starting upload: {} ({} bytes)",
                    file.getName(), fileData.length);

            // Get chunk count
            int totalChunks = fileService.getChunkCount(fileData.length);

            LoggerUtil.info("Total chunks to upload: {}", totalChunks);

            // ⭐ Upload chunks with retry mechanism
            for (int i = 0; i < totalChunks && !cancelled; i++) {
                int start = i * CHUNK_SIZE;
                int end = Math.min(start + CHUNK_SIZE, fileData.length);
                byte[] chunk = new byte[end - start];
                System.arraycopy(fileData, start, chunk, 0, end - start);

                // Retry logic for each chunk
                int returnedFileId = -1;
                int retryCount = 0;
                Exception lastException = null;

                while (returnedFileId < 0 && retryCount < MAX_RETRIES && !cancelled) {
                    try {
                        // ⭐ Server returns fileId (especially important for first chunk)
                        returnedFileId = fileService.uploadFileChunk(
                                fileTransfer, chunk, i, totalChunks);

                        if (returnedFileId < 0) {
                            throw new Exception("Server returned invalid file ID: " + returnedFileId);
                        }

                        // ⭐ Update fileId from server response (critical for first chunk!)
                        if (i == 0) {
                            fileTransfer.setFileId(returnedFileId);
                            LoggerUtil.info("✓ Received file ID from server: {}", returnedFileId);
                        }

                        LoggerUtil.info("✓ Chunk {}/{} uploaded successfully",
                                i + 1, totalChunks);

                    } catch (Exception e) {
                        lastException = e;
                        retryCount++;
                        LoggerUtil.warn("⚠ Chunk {} failed (attempt {}/{}): {}",
                                i, retryCount, MAX_RETRIES, e.getMessage());

                        if (retryCount < MAX_RETRIES) {
                            // Wait before retry (exponential backoff)
                            Thread.sleep(1000 * retryCount);
                        }
                    }
                }

                // If chunk failed after all retries
                if (returnedFileId < 0) {
                    throw new Exception("Failed to upload chunk " + i +
                            " after " + MAX_RETRIES + " attempts: " +
                            (lastException != null ? lastException.getMessage() : "Unknown error"));
                }

                // Update progress on UI thread
                final int chunkIndex = i;
                Platform.runLater(() -> {
                    double progress = (double) (chunkIndex + 1) / totalChunks;
                    int percent = (int) (progress * 100);
                    progressBar.setProgress(progress);
                    progressLabel.setText(percent + "%");
                });

                // Small delay to not overwhelm server
                Thread.sleep(50);
            }

            // Check if cancelled
            if (cancelled) {
                Platform.runLater(() -> {
                    statusLabel.setText("Upload cancelled");
                    progressBar.setProgress(0);
                    progressLabel.setText("0%");
                });
                return;
            }

            // ⭐ Finalize upload with proper error handling
            LoggerUtil.info("Finalizing upload for file ID: {}", fileTransfer.getFileId());

            FileTransfer result = null;
            int finalizeRetries = 0;

            while (result == null && finalizeRetries < MAX_RETRIES) {
                try {
                    result = fileService.finalizeUpload(fileTransfer.getFileId());

                    if (result == null) {
                        throw new Exception("Server returned null result");
                    }

                } catch (Exception e) {
                    finalizeRetries++;
                    LoggerUtil.warn("⚠ Finalize attempt {}/{} failed: {}",
                            finalizeRetries, MAX_RETRIES, e.getMessage());

                    if (finalizeRetries < MAX_RETRIES) {
                        Thread.sleep(1000 * finalizeRetries);
                    } else {
                        throw e; // Give up after max retries
                    }
                }
            }

            // ⭐ Success!
            final FileTransfer finalResult = result;
            Platform.runLater(() -> {
                statusLabel.setText("✓ File uploaded successfully!");
                statusLabel.setStyle("-fx-text-fill: green; -fx-font-weight: bold;");
                progressBar.setProgress(1.0);
                progressLabel.setText("100%");
                cancelButton.setVisible(false);

                LoggerUtil.info("✅ Upload completed: {}", finalResult);

                // Auto-close after 2 seconds
                new Thread(() -> {
                    try {
                        Thread.sleep(2000);
                        Platform.runLater(this::close);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }).start();
            });

        } catch (Exception e) {
            LoggerUtil.error("❌ Error uploading file", e);

            final String errorMsg = e.getMessage() != null ?
                    e.getMessage() : "Unknown error occurred";

            // ⭐ Capture fileId before lambda (fileTransfer might be null)
            final int capturedFileId = (fileTransfer != null) ? fileTransfer.getFileId() : -1;

            Platform.runLater(() -> {
                showError("Upload failed: " + errorMsg);

                // Log detailed error for debugging
                LoggerUtil.error("Upload error details - File: {}, FileId: {}, Error: {}",
                        file.getName(),
                        capturedFileId > 0 ? capturedFileId : "N/A",
                        errorMsg);
            });
        }
    }

    private void cancelUpload() {
        cancelled = true;
        cancelButton.setDisable(true);
        statusLabel.setText("Cancelling...");
        LoggerUtil.info("Upload cancelled by user");
    }

    private void showError(String message) {
        statusLabel.setText("✗ " + message);
        statusLabel.setStyle("-fx-text-fill: red; -fx-font-weight: bold;");
        progressBar.setVisible(false);
        progressLabel.setVisible(false);
        cancelButton.setVisible(false);

        LoggerUtil.error("Upload error shown to user: {}", message);
    }
}