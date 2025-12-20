package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.example.danbainoso.client.*;
import org.example.danbainoso.shared.FileService;
import org.example.danbainoso.shared.models.FileTransfer;
import org.example.danbainoso.shared.models.Group;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.MessageReaction;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.File;
import java.io.IOException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;


public class ChatController {

    @FXML private Label currentUserLabel;
    @FXML private Label statusLabel;
    @FXML private Label chatWithLabel;
    @FXML private Label chatStatusLabel;
    @FXML private Label bottomStatusLabel;
    @FXML private Label unreadCountLabel;
    @FXML private Label typingStatusLabel;
    @FXML private ListView<User> userListView;
    @FXML private TextField searchField;

    @FXML private VBox messageContainer;
    @FXML private ScrollPane messageScrollPane;
    @FXML private TextArea messageInput;
    @FXML private VBox emptyStateView;

    @FXML private Button sendButton;
    @FXML private Button videoCallButton;
    @FXML private Button logoutButton;
    @FXML private Button fileButton;
    @FXML private ToggleButton friendsTabButton;
    @FXML private ToggleButton allUsersTabButton;
    @FXML private Button friendRequestsButton;
    @FXML private TabPane mainTabPane;
    @FXML private ListView<Group> groupListView;
    @FXML private TextField groupSearchField;
    @FXML private Button addFriendChatButton;
    @FXML private Button removeFriendButton;
    @FXML private Button blockChatButton;
    @FXML private Button unblockChatButton;

    private ClientRMI clientRMI;
    private User currentUser;
    private User selectedUser;
    private Timer refreshTimer;
    private WebSocketClient webSocketClient;
    private CallNotificationHandler callHandler;
    private NotificationManager notificationManager;
    private boolean isUserScrolling = false;
    private double lastScrollPosition = 1.0;

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm");
    private Map<String, Object> data;
    private FileService fileService;


    private void connectFileService() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            fileService = (FileService) registry.lookup("FileService");
            LoggerUtil.info("✓ Connected to FileService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to FileService", e);
        }
    }

    private org.example.danbainoso.shared.GroupService groupService;
    
    private void connectGroupService() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            groupService = (org.example.danbainoso.shared.GroupService) registry.lookup("GroupService");
            LoggerUtil.info("✓ Connected to GroupService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to GroupService", e);
        }
    }

    @FXML
    public void initialize() {
        connectWebSocket();
        connectFileService();
        connectGroupService(); // Connect to GroupService
        clientRMI = ClientRMI.getInstance();
        currentUser = clientRMI.getCurrentUser();

        if (currentUser == null) {
            LoggerUtil.error("No user logged in!");
            return;
        }
        messageScrollPane.vvalueProperty().addListener((obs, oldVal, newVal) -> {
            // User is scrolling up (away from bottom)
            if (newVal.doubleValue() < 0.95) {
                isUserScrolling = true;
            } else {
                // User scrolled back to bottom
                isUserScrolling = false;
            }
            lastScrollPosition = newVal.doubleValue();
        });

        // Set current user info
        currentUserLabel.setText(currentUser.getFullName());
        statusLabel.setText("@" + currentUser.getUsername());
        statusLabel.setVisible(true);

        // Initialize notification system
        notificationManager = NotificationManager.getInstance();
        callHandler = new CallNotificationHandler();

        // Connect to WebSocket
        connectWebSocket();

        TypingIndicatorManager typingManager = TypingIndicatorManager.getInstance();
        typingManager.setTypingLabel(typingStatusLabel);
        typingManager.setWebSocketClient(webSocketClient);
        typingManager.setCurrentUserId(currentUser.getUserId());
        // Setup user list
        setupUserList();

        // Setup group list
        setupGroupList();
        
        // Setup tab change listener - auto open group form when Groups tab is selected
        if (mainTabPane != null) {
            mainTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
                if (newTab != null && "Groups".equals(newTab.getText())) {
                    // Auto open group form when Groups tab is selected
                    handleGroups();
                }
            });
        }

        // Load friends by default
        loadFriends();
        
        // Load groups
        loadGroups();

        // Setup search
        searchField.textProperty().addListener((obs, old, newVal) -> filterUsers(newVal));
        groupSearchField.textProperty().addListener((obs, old, newVal) -> filterGroups(newVal));

        // Show empty state initially
        if (emptyStateView != null) {
            emptyStateView.setVisible(true);
        }
        
        // Setup message input
        messageInput.setOnKeyPressed(event -> {
            if (event.getCode().toString().equals("ENTER") && event.isShiftDown()) {
                // Shift+Enter for new line (default behavior)
            } else if (event.getCode().toString().equals("ENTER")) {
                event.consume();
                handleSendMessage();
            }
        });
        messageInput.textProperty().addListener((obs, oldText, newText) -> {
            if (selectedUser != null && webSocketClient != null && webSocketClient.isOpen()) {
                TypingIndicatorManager.getInstance().sendTypingIndicator(selectedUser.getUserId());
            }
        });

        // Start auto-refresh timer (every 3 seconds)
        startAutoRefresh();

        // Update friend requests button
        updateFriendRequestsButton();

        // Update unread count
        updateUnreadCount();
    }

    private void addDateLabel(LocalDate date) {
        HBox dateBox = new HBox();
        dateBox.setAlignment(Pos.CENTER);
        dateBox.setPadding(new Insets(15, 0, 15, 0)); // Khoảng cách trên dưới

        String dateText;
        LocalDate today = LocalDate.now();

        // Logic hiển thị: Hôm nay, Hôm qua hoặc Ngày cụ thể
        if (date.equals(today)) {
            dateText = "Hôm nay";
        } else if (date.equals(today.minusDays(1))) {
            dateText = "Hôm qua";
        } else {
            dateText = date.format(DATE_FORMATTER);
        }

        Label label = new Label(dateText);
        // Style cho khung ngày tháng (nền xám nhạt, bo tròn)
        label.setStyle(
                "-fx-background-color: rgba(0, 0, 0, 0.1);" +
                        "-fx-background-radius: 10;" +
                        "-fx-padding: 5 12;" +
                        "-fx-text-fill: #666;" +
                        "-fx-font-size: 11px;" +
                        "-fx-font-weight: bold;"
        );

        dateBox.getChildren().add(label);
        messageContainer.getChildren().add(dateBox);
    }
    
    private void addBlockWarning(String message) {
        VBox warningBox = new VBox();
        warningBox.setAlignment(Pos.CENTER);
        warningBox.setPadding(new Insets(20, 20, 20, 20));
        warningBox.setStyle(
            "-fx-background-color: #FFF3CD; " +
            "-fx-border-color: #FFE69C; " +
            "-fx-border-width: 1; " +
            "-fx-border-radius: 8; " +
            "-fx-background-radius: 8; " +
            "-fx-spacing: 10;"
        );
        
        Label iconLabel = new Label("🚫");
        iconLabel.setStyle("-fx-font-size: 32px;");
        
        Label messageLabel = new Label(message);
        messageLabel.setStyle(
            "-fx-font-size: 14px; " +
            "-fx-text-fill: #856404; " +
            "-fx-font-weight: 600; " +
            "-fx-text-alignment: center;"
        );
        messageLabel.setWrapText(true);
        messageLabel.setMaxWidth(400);
        
        warningBox.getChildren().addAll(iconLabel, messageLabel);
        messageContainer.getChildren().add(warningBox);
    }


    private void connectWebSocket() {
        try {
            String wsHost = Config.getWebSocketClientHost();
            int wsPort = Config.getWebSocketPort();
            String wsUri = "ws://" + wsHost + ":" + wsPort;
            webSocketClient = new WebSocketClient(wsUri);

            // Set message handler
            webSocketClient.setMessageHandler(this::handleWebSocketMessage);

            // Connect
            webSocketClient.connectBlocking();

            // Register user
            webSocketClient.register(currentUser.getUserId());

            LoggerUtil.info("Connected to WebSocket server");

        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to WebSocket", e);
            showStatus("WebSocket connection failed - using polling mode");
        }
    }

    private void handleWebSocketMessage(java.util.Map<String, Object> data) {
        String type = (String) data.get("type");

        LoggerUtil.info("📨 Received WebSocket message type: {}", type);

        switch (type) {
            case "new_message":
                handleNewMessageNotification(data);
                break;
            case "new_file":  // ⭐ NEW - Handle file notifications
                handleNewFileNotification(data);
                break;
            case "incoming_call":
                handleIncomingCallNotification(data);
                break;
            case "user_status":
                handleUserStatusChange(data);
                break;
            case "typing":
                handleTypingNotification(data);
                break;
            case "reaction":
                handleReactionNotification(data);
                break;
            case "group_message":
                handleGroupMessageNotification(data);
                break;
            case "member_added":
            case "member_left":
                // Reload groups to update member count
                Platform.runLater(this::loadGroups);
                break;
            case "friend_request":
                handleFriendRequestNotification(data);
                break;
            case "friend_request_accepted":
                handleFriendRequestAcceptedNotification(data);
                break;
            case "user_blocked":
                handleUserBlockedNotification(data);
                break;
            case "user_unblocked":
                handleUserUnblockedNotification(data);
                break;
            case "registered":  // ⭐ Handle registration confirmation
                LoggerUtil.info("✓ WebSocket registration confirmed");
                break;
            default:
                LoggerUtil.warn("Unknown message type: {}", type);
        }
    }
    private void handleNewFileNotification(Map<String, Object> data) {
        try {
            int senderId = ((Double) data.get("senderId")).intValue();
            String senderName = (String) data.get("senderName");
            String fileName = (String) data.get("fileName");
            long fileSize = ((Double) data.get("fileSize")).longValue();

            // Format file size
            String formattedSize = formatFileSize(fileSize);

            LoggerUtil.info("📎 File notification: {} sent {} ({})",
                    senderName, fileName, formattedSize);

            // Show desktop notification
            notificationManager.showMessageNotification(
                    senderName,
                    "📎 Sent a file: " + fileName + " (" + formattedSize + ")"
            );

            // If chatting with this user, show status and refresh messages
            if (selectedUser != null && selectedUser.getUserId() == senderId) {
                Platform.runLater(() -> {
                    showStatus("📎 " + senderName + " sent: " + fileName);

                    // Optionally: Show file bubble in chat
                    // You could add a method to display file transfers in the message area
                    // addFileTransferToUI(fileTransfer);
                });
            }

        } catch (Exception e) {
            LoggerUtil.error("Error handling file notification", e);
        }
    }


    private String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.2f KB", bytes / 1024.0);
        } else if (bytes < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
        } else {
            return String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
    }

    private void addFileTransferToUI(FileTransfer fileTransfer) {
        boolean isSentByMe = fileTransfer.getSenderId() == currentUser.getUserId();

        HBox messageBox = new HBox();
        messageBox.setPadding(new Insets(3, 10, 3, 10));
        messageBox.setAlignment(isSentByMe ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);

        VBox bubble = new VBox(8);
        bubble.setPadding(new Insets(12, 15, 12, 15));
        bubble.setMaxWidth(400);

        bubble.getStyleClass().addAll("message-bubble", "message-bubble-shadow");
        if (isSentByMe) {
            bubble.getStyleClass().add("message-bubble-sent");
        } else {
            bubble.getStyleClass().add("message-bubble-received");
        }

        // ⭐ CHECK IF FILE IS IMAGE
        String fileName = fileTransfer.getFileName().toLowerCase();
        boolean isImage = fileName.endsWith(".jpg") || fileName.endsWith(".jpeg") ||
                fileName.endsWith(".png") || fileName.endsWith(".gif") ||
                fileName.endsWith(".bmp") || fileName.endsWith(".webp");

        if (isImage) {
            // ⭐ DISPLAY IMAGE DIRECTLY
            addImagePreview(bubble, fileTransfer, isSentByMe);
        } else {
            // Display as file download
            addFileDownload(bubble, fileTransfer, isSentByMe);
        }

        // Timestamp
        String timeStr = fileTransfer.getUploadedAt() != null ?
                fileTransfer.getUploadedAt().toLocalDateTime().format(TIME_FORMATTER) : "Now";
        Label timeLabel = new Label(timeStr);
        timeLabel.setStyle(isSentByMe ?
                "-fx-text-fill: #E3F2FD; -fx-font-size: 10;" :
                "-fx-text-fill: #666; -fx-font-size: 10;");
        bubble.getChildren().add(timeLabel);

        messageBox.getChildren().add(bubble);
        messageContainer.getChildren().add(messageBox);
    }

    private void addImagePreview(VBox bubble, FileTransfer fileTransfer, boolean isSentByMe) {
        // Filename label
        Label fileNameLabel = new Label("📷 " + fileTransfer.getFileName());
        fileNameLabel.setWrapText(true);
        fileNameLabel.setStyle(isSentByMe ?
                "-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 12;" :
                "-fx-text-fill: black; -fx-font-weight: bold; -fx-font-size: 12;");
        bubble.getChildren().add(fileNameLabel);

        // Image container with loading state
        VBox imageContainer = new VBox(5);
        imageContainer.setAlignment(Pos.CENTER);
        imageContainer.setStyle(
                "-fx-background-color: rgba(0,0,0,0.05);" +
                        "-fx-background-radius: 8;" +
                        "-fx-padding: 10;"
        );

        Label loadingLabel = new Label("Loading image...");
        loadingLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11;");
        imageContainer.getChildren().add(loadingLabel);

        bubble.getChildren().add(imageContainer);

        // Download image in background
        new Thread(() -> {
            try {
                // Create temp file
                File tempFile = File.createTempFile("chat_img_", fileTransfer.getFileName());
                tempFile.deleteOnExit();

                // Download image
                boolean success = clientRMI.downloadFile(
                        fileTransfer.getFileId(),
                        tempFile,
                        (current, total, progress) -> {
                            Platform.runLater(() -> {
                                loadingLabel.setText(String.format("Loading... %d%%", (int)(progress * 100)));
                            });
                        }
                );

                if (success && tempFile.exists()) {
                    Platform.runLater(() -> {
                        try {
                            // Load image
                            javafx.scene.image.Image image = new javafx.scene.image.Image(
                                    tempFile.toURI().toString(),
                                    300, // max width
                                    300, // max height
                                    true, // preserve ratio
                                    true  // smooth
                            );

                            javafx.scene.image.ImageView imageView = new javafx.scene.image.ImageView(image);
                            imageView.setPreserveRatio(true);
                            imageView.setSmooth(true);
                            imageView.setStyle(
                                    "-fx-background-radius: 8;" +
                                            "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.2), 5, 0, 0, 2);" +
                                            "-fx-cursor: hand;"
                            );

                            // Click to view full size
                            imageView.setOnMouseClicked(event -> {
                                showImageFullScreen(tempFile);
                            });

                            // Replace loading with image
                            imageContainer.getChildren().clear();
                            imageContainer.getChildren().add(imageView);
                            imageContainer.setStyle(
                                    "-fx-background-color: transparent;" +
                                            "-fx-padding: 5;"
                            );

                            // Add download button below image
                            Button downloadBtn = new Button("⬇ Save");
                            downloadBtn.setStyle(
                                    "-fx-background-color: " + (isSentByMe ? "#1976D2" : "#4CAF50") + ";" +
                                            "-fx-text-fill: white;" +
                                            "-fx-font-size: 10;" +
                                            "-fx-padding: 4 12;" +
                                            "-fx-background-radius: 10;" +
                                            "-fx-cursor: hand;"
                            );
                            downloadBtn.setOnAction(e -> downloadFile(fileTransfer));
                            bubble.getChildren().add(bubble.getChildren().size() - 1, downloadBtn); // Add before timestamp

                        } catch (Exception e) {
                            LoggerUtil.error("Error displaying image", e);
                            loadingLabel.setText("❌ Failed to load image");
                        }
                    });
                } else {
                    Platform.runLater(() -> {
                        loadingLabel.setText("❌ Failed to download image");
                    });
                }

            } catch (Exception e) {
                LoggerUtil.error("Error loading image preview", e);
                Platform.runLater(() -> {
                    loadingLabel.setText("❌ Error loading image");
                });
            }
        }).start();
    }

    // 6. ⭐ NEW METHOD: Show full screen image
    private void showImageFullScreen(File imageFile) {
        try {
            Stage imageStage = new Stage();
            imageStage.setTitle("Image Viewer");
            imageStage.initModality(Modality.NONE);

            javafx.scene.image.Image image = new javafx.scene.image.Image(
                    imageFile.toURI().toString()
            );

            javafx.scene.image.ImageView imageView = new javafx.scene.image.ImageView(image);
            imageView.setPreserveRatio(true);

            ScrollPane scrollPane = new ScrollPane(imageView);
            scrollPane.setStyle("-fx-background: #000000;");
            scrollPane.setFitToWidth(true);
            scrollPane.setFitToHeight(true);

            // Close on click
            scrollPane.setOnMouseClicked(e -> imageStage.close());

            Scene scene = new Scene(scrollPane, 800, 600);
            imageStage.setScene(scene);
            imageStage.show();

        } catch (Exception e) {
            LoggerUtil.error("Error showing full screen image", e);
        }
    }
    private void addFileDownload(VBox bubble, FileTransfer fileTransfer, boolean isSentByMe) {
        // File header with icon
        HBox fileHeader = new HBox(10);
        fileHeader.setAlignment(Pos.CENTER_LEFT);

        Label fileIcon = new Label(fileTransfer.getFileIcon());
        fileIcon.setStyle("-fx-font-size: 24;");

        VBox fileInfo = new VBox(2);
        Label fileNameLabel = new Label(fileTransfer.getFileName());
        fileNameLabel.setWrapText(true);
        fileNameLabel.setStyle(isSentByMe ?
                "-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 13;" :
                "-fx-text-fill: black; -fx-font-weight: bold; -fx-font-size: 13;");

        Label fileSizeLabel = new Label(fileTransfer.getFormattedSize());
        fileSizeLabel.setStyle(isSentByMe ?
                "-fx-text-fill: #E3F2FD; -fx-font-size: 11;" :
                "-fx-text-fill: #666; -fx-font-size: 11;");

        fileInfo.getChildren().addAll(fileNameLabel, fileSizeLabel);
        fileHeader.getChildren().addAll(fileIcon, fileInfo);

        // Download button
        Button downloadBtn = new Button("⬇ Download");
        downloadBtn.setStyle(
                "-fx-background-color: #4CAF50; " +
                        "-fx-text-fill: white; " +
                        "-fx-font-size: 11; " +
                        "-fx-padding: 5 15; " +
                        "-fx-background-radius: 10; " +
                        "-fx-cursor: hand;"
        );
        downloadBtn.setOnAction(e -> downloadFile(fileTransfer));

        bubble.getChildren().addAll(fileHeader, downloadBtn);
    }

    private void downloadFile(FileTransfer fileTransfer) {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save File");
        fileChooser.setInitialFileName(fileTransfer.getFileName());

        // Set file extension filter
        String fileName = fileTransfer.getFileName();
        if (fileName.contains(".")) {
            String extension = fileName.substring(fileName.lastIndexOf("."));
            fileChooser.getExtensionFilters().add(
                    new FileChooser.ExtensionFilter(
                            extension.toUpperCase() + " Files",
                            "*" + extension
                    )
            );
        }

        File saveLocation = fileChooser.showSaveDialog(messageInput.getScene().getWindow());

        if (saveLocation != null) {
            // Create progress dialog
            Stage progressStage = new Stage();
            progressStage.initModality(Modality.APPLICATION_MODAL);
            progressStage.setTitle("Downloading");
            progressStage.setResizable(false);

            VBox progressRoot = new VBox(15);
            progressRoot.setPadding(new Insets(20));
            progressRoot.setAlignment(Pos.CENTER);
            progressRoot.setPrefWidth(400);

            Label titleLabel = new Label("Downloading: " + fileTransfer.getFileName());
            titleLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");

            ProgressBar progressBar = new ProgressBar(0);
            progressBar.setPrefWidth(350);

            Label statusLabel = new Label("Starting download...");
            statusLabel.setStyle("-fx-text-fill: #666;");

            progressRoot.getChildren().addAll(titleLabel, progressBar, statusLabel);
            progressStage.setScene(new Scene(progressRoot));
            progressStage.show();

            // Download in background
            new Thread(() -> {
                try {
                    boolean success = clientRMI.downloadFile(
                            fileTransfer.getFileId(),
                            saveLocation,
                            (current, total, progress) -> {
                                // Update progress on UI thread
                                Platform.runLater(() -> {
                                    progressBar.setProgress(progress);
                                    statusLabel.setText(String.format(
                                            "Downloading... %d%% (%d/%d chunks)",
                                            (int)(progress * 100), current, total
                                    ));
                                });
                            }
                    );

                    Platform.runLater(() -> {
                        progressStage.close();

                        if (success) {
                            showStatus("✓ Downloaded: " + fileTransfer.getFileName());

                            // Ask if user wants to open file
                            Alert alert = new Alert(Alert.AlertType.INFORMATION);
                            alert.setTitle("Download Complete");
                            alert.setHeaderText("File downloaded successfully!");
                            alert.setContentText("Saved to: " + saveLocation.getAbsolutePath());

                            ButtonType openButton = new ButtonType("Open File");
                            ButtonType closeButton = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
                            alert.getButtonTypes().setAll(openButton, closeButton);

                            alert.showAndWait().ifPresent(response -> {
                                if (response == openButton) {
                                    try {
                                        java.awt.Desktop.getDesktop().open(saveLocation);
                                    } catch (Exception e) {
                                        LoggerUtil.error("Cannot open file", e);
                                        showStatus("Cannot open file");
                                    }
                                }
                            });
                        } else {
                            showStatus("✗ Download failed");
                            Alert alert = new Alert(Alert.AlertType.ERROR);
                            alert.setTitle("Download Failed");
                            alert.setHeaderText("Failed to download file");
                            alert.setContentText("Please try again or check your connection.");
                            alert.showAndWait();
                        }
                    });

                } catch (Exception e) {
                    LoggerUtil.error("Error downloading file", e);
                    Platform.runLater(() -> {
                        progressStage.close();
                        showStatus("✗ Download error: " + e.getMessage());
                    });
                }
            }).start();
        }
    }



    private void handleTypingNotification(java.util.Map<String, Object> data) {
        try {
            int senderId = ((Double) data.get("senderId")).intValue();
            String senderName = (String) data.get("senderName");

            LoggerUtil.debug("Typing notification: {} (ID: {}) is typing", senderName, senderId);

            // Chỉ hiển thị nếu đang chat với người đó
            if (selectedUser != null && selectedUser.getUserId() == senderId) {
                Platform.runLater(() -> {
                    typingStatusLabel.setText(senderName + " is typing...");
                    typingStatusLabel.setVisible(true);

                    // Tự động ẩn sau 3 giây
                    new Timer().schedule(new TimerTask() {
                        @Override
                        public void run() {
                            Platform.runLater(() -> typingStatusLabel.setVisible(false));
                        }
                    }, 3000);
                });
            }
        } catch (Exception e) {
            LoggerUtil.error("Error handling typing notification", e);
        }
    }
    private void handleNewMessageNotification(java.util.Map<String, Object> data) {
        int senderId = ((Double) data.get("senderId")).intValue();
        String senderName = (String) data.get("senderName");
        String preview = (String) data.get("preview");

        // If chatting with this user, refresh messages
        if (selectedUser != null && selectedUser.getUserId() == senderId) {
            loadMessages();
            // Don't show popup notification if already viewing this chat
        } else {
            // Only show popup notification if NOT viewing this user's chat
            notificationManager.showMessageNotification(senderName, preview);
        }

        // Update unread count
        updateUnreadCount();
    }

    private void handleIncomingCallNotification(java.util.Map<String, Object> data) {
        int callerId = ((Double) data.get("callerId")).intValue();
        String callerName = (String) data.get("callerName");
        int callId = ((Double) data.get("callId")).intValue();

        callHandler.handleIncomingCall(callerId, callerName, callId);
    }

    private void handleUserStatusChange(java.util.Map<String, Object> data) {
        int userId = ((Double) data.get("userId")).intValue();
        String status = (String) data.get("status");

        // Refresh user list to update status
        if (friendsTabButton.isSelected()) {
            loadFriends();
        } else {
            loadAllUsers();
        }

        // Show notification if it's a friend
        // (In real app, check if user is in friend list)
    }

    private void handleGroupMessageNotification(java.util.Map<String, Object> data) {
        int groupId = ((Double) data.get("groupId")).intValue();
        String senderName = (String) data.get("senderName");
        String preview = (String) data.get("preview");

        // Show notification
        notificationManager.showGroupNotification("Group", senderName, preview);

        // Reload groups to update member count and last message
        loadGroups();
    }

    private void setupUserList() {
        userListView.setCellFactory(param -> new ListCell<>() {
            @Override
            protected void updateItem(User user, boolean empty) {
                super.updateItem(user, empty);

                if (empty || user == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    HBox container = new HBox(10);
                    container.setAlignment(Pos.CENTER_LEFT);
                    container.setPadding(new Insets(8));

                    // Status indicator
                    Label statusDot = new Label("●");
                    statusDot.setStyle("-fx-font-size: 16;");
                    if (user.isOnline()) {
                        statusDot.setTextFill(Color.GREEN);
                    } else {
                        statusDot.setTextFill(Color.GRAY);
                    }

                    // User info
                    VBox userInfo = new VBox(2);
                    Label nameLabel = new Label(user.getFullName());
                    nameLabel.setFont(Font.font("System", FontWeight.BOLD, 13));
                    Label usernameLabel = new Label("@" + user.getUsername());
                    usernameLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11;");
                    userInfo.getChildren().addAll(nameLabel, usernameLabel);

                    // Check if user is friend
                    boolean isFriend = clientRMI.isFriend(currentUser.getUserId(), user.getUserId());
                    boolean isBlocked = clientRMI.isBlocked(currentUser.getUserId(), user.getUserId());
                    
                    // Only show Add Friend button if not friend and not blocked
                    if (!isFriend && !isBlocked) {
                        Button addFriendBtn = new Button("➕");
                        addFriendBtn.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white; -fx-font-size: 10; -fx-padding: 2 6; -fx-background-radius: 3;");
                        addFriendBtn.setTooltip(new Tooltip("Add Friend"));
                        addFriendBtn.setOnAction(e -> {
                            // Change button to "Sent" after clicking
                            addFriendBtn.setText("Sent");
                            addFriendBtn.setDisable(true);
                            addFriendBtn.setStyle("-fx-background-color: #9E9E9E; -fx-text-fill: white; -fx-font-size: 10; -fx-padding: 2 6; -fx-background-radius: 3;");
                            handleAddFriendByEmail(user.getEmail());
                        });
                        container.getChildren().addAll(statusDot, userInfo, addFriendBtn);
                    } else {
                        container.getChildren().addAll(statusDot, userInfo);
                    }
                    
                    setGraphic(container);
                }
            }
        });

        // Handle user selection
        userListView.getSelectionModel().selectedItemProperty().addListener(
                (obs, oldUser, newUser) -> {
                    if (newUser != null && !newUser.equals(currentUser)) {
                        selectUser(newUser);
                    }
                }
        );

        // Add context menu for block
        ContextMenu contextMenu = new ContextMenu();
        MenuItem blockItem = new MenuItem("Block User");
        blockItem.setOnAction(e -> {
            User user = userListView.getSelectionModel().getSelectedItem();
            if (user != null) {
                selectedUser = user;
                handleBlockUser();
            }
        });
        contextMenu.getItems().add(blockItem);
        userListView.setContextMenu(contextMenu);
    }

    private void setupGroupList() {
        groupListView.setCellFactory(param -> new ListCell<>() {
            @Override
            protected void updateItem(Group group, boolean empty) {
                super.updateItem(group, empty);
                if (empty || group == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    VBox container = new VBox(5);
                    container.setPadding(new Insets(8));

                    Label nameLabel = new Label(group.getGroupName());
                    nameLabel.setFont(Font.font("System", FontWeight.BOLD, 14));

                    // Member count will only show when viewing Members dialog

                    container.getChildren().add(nameLabel);
                    setGraphic(container);
                }
            }
        });

        groupListView.getSelectionModel().selectedItemProperty().addListener(
                (obs, oldGroup, newGroup) -> {
                    if (newGroup != null) {
                        // Open group window with selected group
                        handleGroups(newGroup);
                    }
                }
        );
    }

    private void loadGroups() {
        new Thread(() -> {
            try {
                Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
                org.example.danbainoso.shared.GroupService groupService = 
                    (org.example.danbainoso.shared.GroupService) registry.lookup("GroupService");
                
                List<Group> groups = groupService.getUserGroups(currentUser.getUserId());

                Platform.runLater(() -> {
                    // Preserve selection if possible
                    Group selected = groupListView.getSelectionModel().getSelectedItem();
                    int selectedId = selected != null ? selected.getGroupId() : -1;
                    
                    groupListView.getItems().clear();
                    groupListView.getItems().addAll(groups);
                    
                    // Restore selection if group still exists
                    if (selectedId > 0) {
                        for (int i = 0; i < groupListView.getItems().size(); i++) {
                            if (groupListView.getItems().get(i).getGroupId() == selectedId) {
                                groupListView.getSelectionModel().select(i);
                                break;
                            }
                        }
                    }
                });

            } catch (Exception e) {
                LoggerUtil.error("Error loading groups", e);
            }
        }).start();
    }

    private void loadFriends() {
        new Thread(() -> {
            List<User> friends = clientRMI.getFriends();

            Platform.runLater(() -> {
                // Preserve selection
                User selected = userListView.getSelectionModel().getSelectedItem();
                int selectedId = selected != null ? selected.getUserId() : -1;
                
                userListView.getItems().clear();
                friends.forEach(userListView.getItems()::add);

                // Restore selection if user still exists
                if (selectedId > 0) {
                    for (int i = 0; i < userListView.getItems().size(); i++) {
                        if (userListView.getItems().get(i).getUserId() == selectedId) {
                            userListView.getSelectionModel().select(i);
                            break;
                        }
                    }
                }

                bottomStatusLabel.setText("Loaded " + userListView.getItems().size() + " friends");
            });
        }).start();
    }

    private void loadAllUsers() {
        new Thread(() -> {
            List<User> allUsers = clientRMI.getAllUsers();

            Platform.runLater(() -> {
                // Preserve selection
                User selected = userListView.getSelectionModel().getSelectedItem();
                int selectedId = selected != null ? selected.getUserId() : -1;
                
                userListView.getItems().clear();
                allUsers.stream()
                        .filter(u -> u.getUserId() != currentUser.getUserId())
                        .forEach(userListView.getItems()::add);

                // Restore selection if user still exists
                if (selectedId > 0) {
                    for (int i = 0; i < userListView.getItems().size(); i++) {
                        if (userListView.getItems().get(i).getUserId() == selectedId) {
                            userListView.getSelectionModel().select(i);
                            break;
                        }
                    }
                }

                bottomStatusLabel.setText("Loaded " + userListView.getItems().size() + " users");
            });
        }).start();
    }

    private void filterUsers(String searchText) {
        if (searchText == null || searchText.trim().isEmpty()) {
            if (friendsTabButton.isSelected()) {
                loadFriends();
            } else {
                loadAllUsers();
            }
            return;
        }

        String search = searchText.toLowerCase();
        new Thread(() -> {
            // Search in all users (not just friends)
            List<User> allUsers = clientRMI.getAllUsers();

            Platform.runLater(() -> {
                userListView.getItems().clear();
                allUsers.stream()
                        .filter(u -> u.getUserId() != currentUser.getUserId())
                        .filter(u -> u.getFullName().toLowerCase().contains(search) ||
                                u.getUsername().toLowerCase().contains(search) ||
                                u.getEmail().toLowerCase().contains(search))
                        .forEach(userListView.getItems()::add);

                bottomStatusLabel.setText("Found " + userListView.getItems().size() + " users");
            });
        }).start();
    }

    private void filterGroups(String searchText) {
        if (searchText == null || searchText.trim().isEmpty()) {
            loadGroups();
            return;
        }

        String search = searchText.toLowerCase();
        new Thread(() -> {
            try {
                List<Group> groups = groupService.getUserGroups(currentUser.getUserId());
                List<Group> filtered = groups.stream()
                        .filter(g -> g.getGroupName().toLowerCase().contains(search))
                        .collect(java.util.stream.Collectors.toList());

                Platform.runLater(() -> {
                    // Preserve selection
                    Group selected = groupListView.getSelectionModel().getSelectedItem();
                    int selectedId = selected != null ? selected.getGroupId() : -1;
                    
                    groupListView.getItems().clear();
                    groupListView.getItems().addAll(filtered);
                    
                    // Restore selection if group still exists
                    if (selectedId > 0) {
                        for (int i = 0; i < groupListView.getItems().size(); i++) {
                            if (groupListView.getItems().get(i).getGroupId() == selectedId) {
                                groupListView.getSelectionModel().select(i);
                                break;
                            }
                        }
                    }
                });

            } catch (Exception e) {
                LoggerUtil.error("Error filtering groups", e);
            }
        }).start();
    }

    private void selectUser(User user) {
        selectedUser = user;
        chatWithLabel.setText(user.getFullName());
        chatStatusLabel.setText(user.isOnline() ? "Online" : "Offline");

        sendButton.setDisable(false);
        fileButton.setDisable(false);
        videoCallButton.setDisable(!user.isOnline());

        TypingIndicatorManager.getInstance().clearAll();
        
        // Hide empty state, show messages
        if (emptyStateView != null) {
            emptyStateView.setVisible(false);
        }
        
        // Update chat header buttons
        updateChatHeaderButtons(user);
        
        // Show video call button
        videoCallButton.setVisible(true);

        // Load messages
        loadMessages();
    }


    private void updateChatHeaderButtons(User user) {
        if (user == null) {
            addFriendChatButton.setVisible(false);
            removeFriendButton.setVisible(false);
            blockChatButton.setVisible(false);
            unblockChatButton.setVisible(false);
            videoCallButton.setVisible(false);
            return;
        }

        boolean isFriend = clientRMI.isFriend(currentUser.getUserId(), user.getUserId());
        boolean iBlockedThem = clientRMI.isBlocked(currentUser.getUserId(), user.getUserId());
        boolean theyBlockedMe = clientRMI.isBlocked(user.getUserId(), currentUser.getUserId());

        // Show appropriate buttons based on relationship status
        if (iBlockedThem) {
            // I blocked them: Only show Unblock button, hide all other actions
            addFriendChatButton.setVisible(false);
            removeFriendButton.setVisible(false);
            blockChatButton.setVisible(false);
            unblockChatButton.setVisible(true);
            videoCallButton.setVisible(false);
            videoCallButton.setDisable(true);
            
            // Disable messaging
            sendButton.setDisable(true);
            fileButton.setDisable(true);
            messageInput.setDisable(true);
            messageInput.setPromptText("You have blocked this user");
        } else if (theyBlockedMe) {
            // They blocked me: Hide ALL action buttons
            addFriendChatButton.setVisible(false);
            removeFriendButton.setVisible(false);
            blockChatButton.setVisible(false);
            unblockChatButton.setVisible(false);
            videoCallButton.setVisible(false);
            videoCallButton.setDisable(true);
            
            // Disable messaging
            sendButton.setDisable(true);
            fileButton.setDisable(true);
            messageInput.setDisable(true);
            messageInput.setPromptText("This user has blocked you");
        } else if (isFriend) {
            // User is friend: Show Remove Friend and Block buttons
            addFriendChatButton.setVisible(false);
            removeFriendButton.setVisible(true);
            blockChatButton.setVisible(true);
            unblockChatButton.setVisible(false);
            videoCallButton.setVisible(true);
            videoCallButton.setDisable(!user.isOnline()); // Only enable if online
            
            // Enable messaging
            sendButton.setDisable(false);
            fileButton.setDisable(false);
            messageInput.setDisable(false);
            messageInput.setPromptText("Type a message...");
        } else {
            // Not friend and not blocked: Show Add Friend and Block buttons
            addFriendChatButton.setVisible(true);
            addFriendChatButton.setText("Add Friend");
            addFriendChatButton.setDisable(false);
            addFriendChatButton.setStyle("");
            removeFriendButton.setVisible(false);
            blockChatButton.setVisible(true);
            unblockChatButton.setVisible(false);
            videoCallButton.setVisible(true);
            videoCallButton.setDisable(!user.isOnline()); // Only enable if online
            
            // Enable messaging (can message non-friends)
            sendButton.setDisable(false);
            fileButton.setDisable(false);
            messageInput.setDisable(false);
            messageInput.setPromptText("Type a message...");
        }
    }

    private void loadMessages() {
        if (selectedUser == null) return;

        new Thread(() -> {
            // Check block status
            boolean iBlockedThem = clientRMI.isBlocked(currentUser.getUserId(), selectedUser.getUserId());
            boolean theyBlockedMe = clientRMI.isBlocked(selectedUser.getUserId(), currentUser.getUserId());

            // Lấy dữ liệu từ server
            List<Message> messages = clientRMI.getMessages(selectedUser.getUserId(), 50);
            List<FileTransfer> files = clientRMI.getFilesBetweenUsers(selectedUser.getUserId(), 50);

            Platform.runLater(() -> {
                // ⭐ LƯU SCROLL STATE - chỉ auto-scroll nếu đang ở đáy
                boolean shouldAutoScroll = !isUserScrolling && lastScrollPosition >= 0.95;

                // Xóa danh sách cũ
                messageContainer.getChildren().clear();

                // Show block warning
                if (iBlockedThem) {
                    addBlockWarning("You have blocked " + selectedUser.getFullName() + ". Unblock to send messages.");
                } else if (theyBlockedMe) {
                    addBlockWarning(selectedUser.getFullName() + " has blocked you. You cannot send messages.");
                }

                // Gộp và sắp xếp timeline
                List<TimelineItem> timeline = new ArrayList<>();
                for (Message msg : messages) {
                    timeline.add(new TimelineItem(msg.getCreatedAt(), msg, null));
                }
                for (FileTransfer file : files) {
                    timeline.add(new TimelineItem(file.getUploadedAt(), null, file));
                }
                timeline.sort(Comparator.comparing(item -> item.timestamp));

                // Vẽ giao diện
                LocalDate lastDate = null;
                for (TimelineItem item : timeline) {
                    LocalDateTime itemDateTime = item.timestamp.toLocalDateTime();
                    LocalDate itemDate = itemDateTime.toLocalDate();

                    if (lastDate == null || !itemDate.equals(lastDate)) {
                        addDateLabel(itemDate);
                        lastDate = itemDate;
                    }

                    if (item.message != null) {
                        addMessageToUI(item.message);
                    } else if (item.file != null) {
                        addFileTransferToUI(item.file);
                    }
                }

                // ⭐ KHÔI PHỤC SCROLL - chỉ scroll xuống nếu cần
                messageContainer.applyCss();
                messageContainer.layout();

                if (shouldAutoScroll) {
                    scrollToBottom();
                } else {
                    // Giữ nguyên vị trí scroll
                    messageScrollPane.setVvalue(lastScrollPosition);
                }
            });
        }).start();
    }





    private static class TimelineItem {
        Timestamp timestamp;
        Message message;
        FileTransfer file;

        TimelineItem(Timestamp timestamp, Message message, FileTransfer file) {
            this.timestamp = timestamp;
            this.message = message;
            this.file = file;
        }
    }

    private void addMessageToUI(Message message) {
        boolean isSentByMe = message.getSenderId() == currentUser.getUserId();

        HBox messageBox = new HBox();
        messageBox.setPadding(new Insets(3, 10, 3, 10));
        messageBox.setAlignment(isSentByMe ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);

        // Message bubble with CSS classes
        VBox bubble = new VBox(4);
        bubble.setPadding(new Insets(10, 15, 10, 15));
        bubble.setMaxWidth(400);
        
        // Apply CSS classes for cleaner styling
        bubble.getStyleClass().addAll("message-bubble", "message-bubble-shadow");
        if (isSentByMe) {
            bubble.getStyleClass().add("message-bubble-sent");
        } else {
            bubble.getStyleClass().add("message-bubble-received");
        }

        // Message content
        Label contentLabel = new Label(message.getContent());
        contentLabel.setWrapText(true);
        contentLabel.getStyleClass().add(isSentByMe ? "message-text-sent" : "message-text-received");

        // Timestamp
        String timeStr = message.getCreatedAt() != null ?
                message.getCreatedAt().toLocalDateTime().format(TIME_FORMATTER) : "Now";
        Label timeLabel = new Label(timeStr);
        timeLabel.getStyleClass().add(isSentByMe ? "message-timestamp-sent" : "message-timestamp");

        bubble.getChildren().addAll(contentLabel, timeLabel);

        // ⭐ ADD REACTIONS DISPLAY
        HBox reactionsBox = createReactionsBox(message);
        if (reactionsBox != null) {
            bubble.getChildren().add(reactionsBox);
        }

        // ⭐ ADD RIGHT-CLICK MENU FOR REACTIONS
        ContextMenu contextMenu = createReactionMenu(message, bubble);
        bubble.setOnContextMenuRequested(event -> {
            contextMenu.show(bubble, event.getScreenX(), event.getScreenY());
        });

        messageBox.getChildren().add(bubble);
        messageContainer.getChildren().add(messageBox);
    }


    private HBox createReactionsBox(Message message) {
        try {
            List<MessageReaction> reactions = clientRMI.getMessageReactions(message.getMessageId());

            if (reactions == null || reactions.isEmpty()) {
                return null;
            }

            HBox reactionsBox = new HBox(5);
            reactionsBox.setAlignment(Pos.CENTER_LEFT);
            reactionsBox.setPadding(new Insets(5, 0, 0, 0));

            // Group reactions by emoji
            Map<String, List<MessageReaction>> groupedReactions = reactions.stream()
                    .collect(Collectors.groupingBy(MessageReaction::getEmoji));

            for (Map.Entry<String, List<MessageReaction>> entry : groupedReactions.entrySet()) {
                String emoji = entry.getKey();
                List<MessageReaction> emojiReactions = entry.getValue();

                // Create reaction badge
                Label reactionLabel = new Label(emoji + " " + emojiReactions.size());

                // Check if current user reacted with this emoji
                boolean currentUserReacted = emojiReactions.stream()
                        .anyMatch(r -> r.getUserId() == currentUser.getUserId());

                if (currentUserReacted) {
                    reactionLabel.setStyle(
                            "-fx-background-color: #2196F3; " +
                                    "-fx-text-fill: white; " +
                                    "-fx-background-radius: 10; " +
                                    "-fx-padding: 2 6; " +
                                    "-fx-font-size: 11; " +
                                    "-fx-border-color: #1976D2; " +
                                    "-fx-border-radius: 10; " +
                                    "-fx-border-width: 1; " +
                                    "-fx-cursor: hand;"
                    );
                } else {
                    reactionLabel.setStyle(
                            "-fx-background-color: rgba(255, 255, 255, 0.8); " +
                                    "-fx-background-radius: 10; " +
                                    "-fx-padding: 2 6; " +
                                    "-fx-font-size: 11; " +
                                    "-fx-border-color: #ccc; " +
                                    "-fx-border-radius: 10; " +
                                    "-fx-border-width: 1; " +
                                    "-fx-cursor: hand;"
                    );
                }

                // Show tooltip with users who reacted
                String usersList = emojiReactions.stream()
                        .map(r -> r.getUsername() != null ? r.getUsername() : "User " + r.getUserId())
                        .collect(Collectors.joining(", "));
                Tooltip tooltip = new Tooltip(usersList);
                Tooltip.install(reactionLabel, tooltip);

                // Click to toggle reaction
                reactionLabel.setOnMouseClicked(event -> {
                    new Thread(() -> {
                        boolean success;
                        if (currentUserReacted) {
                            success = clientRMI.removeMessageReaction(message.getMessageId(), emoji);
                            LoggerUtil.info("Removing reaction: {}", success);
                        } else {
                            success = clientRMI.addMessageReaction(message.getMessageId(), emoji);
                            LoggerUtil.info("Adding reaction: {}", success);
                        }

                        Platform.runLater(() -> {
                            if (success) {
                                // Refresh messages to show updated reactions
                                if (selectedUser != null) {
                                    loadMessages();
                                }
                            } else {
                                showStatus("Failed to update reaction");
                            }
                        });
                    }).start();
                });

                reactionsBox.getChildren().add(reactionLabel);
            }

            return reactionsBox;

        } catch (Exception e) {
            LoggerUtil.error("Error creating reactions box", e);
            return null;
        }
    }





    /**
     * ⭐ Create right-click context menu for reactions
     */
    private ContextMenu createReactionMenu(Message message, VBox bubble) {
        ContextMenu menu = new ContextMenu();

        // Common emojis
        String[] emojis = {"👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "✨"};

        Label headerLabel = new Label("React with:");
        headerLabel.setStyle("-fx-font-weight: bold; -fx-padding: 5;");
        MenuItem header = new MenuItem();
        header.setGraphic(headerLabel);
        header.setDisable(true);
        menu.getItems().add(header);

        for (String emoji : emojis) {
            MenuItem item = new MenuItem(emoji + "  ");
            item.setStyle("-fx-font-size: 16;");
            item.setOnAction(event -> {
                new Thread(() -> {
                    boolean success = clientRMI.addMessageReaction(message.getMessageId(), emoji);

                    Platform.runLater(() -> {
                        if (success) {
                            // Refresh messages to show new reaction
                            if (selectedUser != null) {
                                loadMessages();
                            }
                            showStatus("Reaction added: " + emoji);
                        } else {
                            showStatus("Failed to add reaction");
                        }
                    });
                }).start();
            });
            menu.getItems().add(item);
        }

        return menu;
    }

    /**
     * Handle reaction notification from WebSocket
     */
    private void handleReactionNotification(java.util.Map<String, Object> data) {
        try {
            int messageId = ((Double) data.get("messageId")).intValue();

            LoggerUtil.debug("Reaction update for message: {}", messageId);

            // Refresh messages if this message is visible
            Platform.runLater(() -> {
                if (selectedUser != null) {
                    loadMessages();
                }
            });
        } catch (Exception e) {
            LoggerUtil.error("Error handling reaction notification", e);
        }
    }

    @FXML
    private void handleSendMessage() {
        String content = messageInput.getText().trim();
        if (content.isEmpty()) {
            return;
        }

        // Send to user
        if (selectedUser != null) {
            sendUserMessage(content);
        } else {
            showStatus("Please select a user first");
            return;
        }
    }
    
    private void sendUserMessage(String content) {
        if (selectedUser == null) return;

        // Disable send button
        sendButton.setDisable(true);

        new Thread(() -> {
            boolean success = clientRMI.sendMessage(selectedUser.getUserId(), content);

            Platform.runLater(() -> {
                sendButton.setDisable(false);

                if (success) {
                    // Create message object for UI
                    Message msg = new Message(
                            currentUser.getUserId(),
                            selectedUser.getUserId(),
                            content
                    );
                    msg.setCreatedAt(new java.sql.Timestamp(System.currentTimeMillis()));

                    addMessageToUI(msg);
                    messageInput.clear();
                    scrollToBottom();
                    showStatus("Message sent");
                } else {
                    showStatus("Cannot send message. You may be blocked.");
                    notificationManager.showSystemNotification(
                        "Message Blocked",
                        "Cannot send message. One of you may have blocked the other.",
                        NotificationManager.NotificationType.ERROR
                    );
                }
            });
        }).start();
    }
    

    @FXML
    private void handleVideoCall() {
        if (selectedUser == null || !selectedUser.isOnline()) {
            showStatus("User is not available for video call");
            return;
        }

        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/example/danbainoso/client/ui/videocall.fxml"));
            Parent root = loader.load();

            VideoCallController controller = loader.getController();
            controller.initCall(selectedUser, false); // Outgoing call

            Stage callStage = new Stage();
            callStage.setTitle("Video Call - " + selectedUser.getFullName());
            callStage.setScene(new javafx.scene.Scene(root, 800, 600));
            callStage.show();

        } catch (IOException e) {
            LoggerUtil.error("Error opening video call window", e);
            showStatus("Failed to start video call");
        }
    }

    @FXML
    private void handleLogout() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Logout");
        alert.setHeaderText("Are you sure you want to logout?");
        alert.setContentText("You will be disconnected from the chat.");

        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                stopAutoRefresh();
                clientRMI.logout();

                // Close chat window and reopen login
                Platform.exit();
            }
        });
    }

    @FXML
    private void handleFriendsTab() {
        allUsersTabButton.setSelected(false);
        friendsTabButton.setSelected(true);
        searchField.clear();
        loadFriends();
    }

    @FXML
    private void handleAllUsersTab() {
        friendsTabButton.setSelected(false);
        allUsersTabButton.setSelected(true);
        searchField.clear();
        loadAllUsers();
    }

    @FXML
    private void handleFriendRequests() {
        showFriendRequestsDialog();
    }

    private void handleFriendRequestNotification(Map<String, Object> data) {
        int requesterId = ((Double) data.get("requesterId")).intValue();
        String requesterName = (String) data.get("requesterName");
        
        Platform.runLater(() -> {
            // Show notification
            notificationManager.showMessageNotification(
                requesterName,
                "sent you a friend request"
            );
            
            // Update button text to show count
            updateFriendRequestsButton();
        });
    }

    private void handleFriendRequestAcceptedNotification(Map<String, Object> data) {
        int accepterId = ((Double) data.get("accepterId")).intValue();
        String accepterName = (String) data.get("accepterName");
        
        Platform.runLater(() -> {
            showStatus(accepterName + " accepted your friend request");
            // Refresh friends list
            if (friendsTabButton.isSelected()) {
                loadFriends();
            }
        });
    }
    
    private void handleUserBlockedNotification(Map<String, Object> data) {
        int blockerId = ((Double) data.get("blockerId")).intValue();
        String blockerName = (String) data.get("blockerName");

        Platform.runLater(() -> {
            // Show notification
            notificationManager.showSystemNotification(
                    "User Action",
                    "You can no longer message " + blockerName,
                    NotificationManager.NotificationType.WARNING
            );

            // If currently viewing this user, update UI
            if (selectedUser != null && selectedUser.getUserId() == blockerId) {
                updateChatHeaderButtons(selectedUser);
            }
            
            // Refresh user list
            if (friendsTabButton.isSelected()) {
                loadFriends();
            } else {
                loadAllUsers();
            }
        });
    }
    
    private void handleUserUnblockedNotification(Map<String, Object> data) {
        int blockerId = ((Double) data.get("blockerId")).intValue();
        String blockerName = (String) data.get("blockerName");

        Platform.runLater(() -> {
            // Show notification
            notificationManager.showSystemNotification(
                    "User Action",
                    "You can now message " + blockerName,
                    NotificationManager.NotificationType.SUCCESS
            );

            // If currently viewing this user, update UI
            if (selectedUser != null && selectedUser.getUserId() == blockerId) {
                updateChatHeaderButtons(selectedUser);
            }
            
            // Refresh user list
            if (friendsTabButton.isSelected()) {
                loadFriends();
            } else {
                loadAllUsers();
            }
        });
    }

    private void updateFriendRequestsButton() {
        new Thread(() -> {
            List<User> pending = clientRMI.getPendingRequests();
            int count = pending.size();
            Platform.runLater(() -> {
                if (count > 0) {
                    friendRequestsButton.setText(count + "");
                    friendRequestsButton.setStyle("-fx-background-color: #FF5722; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 14px;");
                } else {
                    friendRequestsButton.setText("👤+");
                    friendRequestsButton.setStyle("");
                }
            });
        }).start();
    }

    private void showFriendRequestsDialog() {
        try {
            Stage dialogStage = new Stage();
            dialogStage.setTitle("Friend Requests");
            dialogStage.initModality(Modality.WINDOW_MODAL);
            dialogStage.initOwner(friendRequestsButton.getScene().getWindow());

            VBox root = new VBox(10);
            root.setPadding(new Insets(15));
            root.setStyle("-fx-background-color: white;");

            Label titleLabel = new Label("Pending Friend Requests");
            titleLabel.setStyle("-fx-font-size: 16; -fx-font-weight: bold;");
            root.getChildren().add(titleLabel);

            ListView<User> requestsList = new ListView<>();
            requestsList.setPrefHeight(300);

            // Load pending requests
            new Thread(() -> {
                List<User> pending = clientRMI.getPendingRequests();
                Platform.runLater(() -> {
                    requestsList.getItems().addAll(pending);
                    
                    if (pending.isEmpty()) {
                        Label emptyLabel = new Label("No pending requests");
                        emptyLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 12;");
                        root.getChildren().add(emptyLabel);
                    }
                });
            }).start();

            // Custom cell factory for requests
            requestsList.setCellFactory(param -> new ListCell<>() {
                @Override
                protected void updateItem(User user, boolean empty) {
                    super.updateItem(user, empty);
                    if (empty || user == null) {
                        setText(null);
                        setGraphic(null);
                    } else {
                        HBox container = new HBox(10);
                        container.setAlignment(Pos.CENTER_LEFT);
                        container.setPadding(new Insets(8));

                        VBox userInfo = new VBox(2);
                        Label nameLabel = new Label(user.getFullName());
                        nameLabel.setFont(Font.font("System", FontWeight.BOLD, 13));
                        Label usernameLabel = new Label("@" + user.getUsername());
                        usernameLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11;");
                        userInfo.getChildren().addAll(nameLabel, usernameLabel);

                        Button acceptBtn = new Button("✓ Accept");
                        acceptBtn.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white; -fx-font-size: 11; -fx-padding: 5 10;");
                        acceptBtn.setOnAction(e -> {
                            handleAcceptFriendRequest(user.getUserId());
                            requestsList.getItems().remove(user);
                            updateFriendRequestsButton();
                        });

                        Button declineBtn = new Button("✗ Decline");
                        declineBtn.setStyle("-fx-background-color: #f44336; -fx-text-fill: white; -fx-font-size: 11; -fx-padding: 5 10;");
                        declineBtn.setOnAction(e -> {
                            handleDeclineFriendRequest(user.getUserId());
                            requestsList.getItems().remove(user);
                            updateFriendRequestsButton();
                        });

                        HBox buttons = new HBox(5);
                        buttons.getChildren().addAll(acceptBtn, declineBtn);

                        container.getChildren().addAll(userInfo, new Region(), buttons);
                        setGraphic(container);
                    }
                }
            });

            root.getChildren().add(requestsList);

            Button closeBtn = new Button("Close");
            closeBtn.setOnAction(e -> dialogStage.close());
            closeBtn.setStyle("-fx-padding: 8 20;");
            root.getChildren().add(closeBtn);

            Scene scene = new Scene(root, 400, 400);
            dialogStage.setScene(scene);
            dialogStage.show();

        } catch (Exception e) {
            LoggerUtil.error("Error showing friend requests dialog", e);
            showStatus("Failed to open friend requests");
        }
    }

    private void handleAcceptFriendRequest(int friendId) {
        new Thread(() -> {
            boolean success = clientRMI.acceptFriendRequest(friendId);
            Platform.runLater(() -> {
                if (success) {
                    showStatus("Friend request accepted");
                    // Refresh friends list
                    if (friendsTabButton.isSelected()) {
                        loadFriends();
                    }
                } else {
                    showStatus("Failed to accept friend request");
                }
            });
        }).start();
    }

    private void handleDeclineFriendRequest(int friendId) {
        new Thread(() -> {
            boolean success = clientRMI.rejectFriendRequest(friendId);
            Platform.runLater(() -> {
                if (success) {
                    showStatus("Friend request declined");
                } else {
                    showStatus("Failed to decline friend request");
                }
            });
        }).start();
    }

    private void handleAddFriendByEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            showStatus("Email cannot be empty");
            return;
        }

        new Thread(() -> {
            boolean success = clientRMI.sendFriendRequestByEmail(email.trim());
            Platform.runLater(() -> {
                if (success) {
                    showStatus("Friend request sent to " + email);
                    // Show notification popup
                    notificationManager.showMessageNotification(
                        "Friend Request Sent",
                        "Your friend request has been sent successfully"
                    );
                    // Refresh the list
                    if (friendsTabButton.isSelected()) {
                        loadFriends();
                    } else {
                        loadAllUsers();
                    }
                } else {
                    showStatus("Failed to send friend request. User not found or already friends.");
                }
            });
        }).start();
    }

    @FXML
    private void handleBlockUser() {
        if (selectedUser == null) {
            showStatus("Please select a user first");
            return;
        }

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Block User");
        alert.setHeaderText("Block " + selectedUser.getFullName() + "?");
        alert.setContentText("You will not be able to send or receive messages from this user. You can unblock them later.");

        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                new Thread(() -> {
                    boolean success = clientRMI.blockUser(selectedUser.getUserId());
                    Platform.runLater(() -> {
                        if (success) {
                            showStatus("User blocked");
                            // Disable messaging
                            sendButton.setDisable(true);
                            fileButton.setDisable(true);
                            messageInput.setDisable(true);
                            messageInput.setPromptText("You cannot message blocked users");
                            // Update chat header buttons
                            updateChatHeaderButtons(selectedUser);
                            // Refresh list based on current tab
                            if (friendsTabButton.isSelected()) {
                                loadFriends();
                            } else {
                                loadAllUsers();
                            }
                        } else {
                            showStatus("Failed to block user");
                        }
                    });
                }).start();
            }
        });
    }
    
    @FXML
    private void handleRemoveFriend() {
        if (selectedUser == null) {
            showStatus("Please select a user first");
            return;
        }

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Remove Friend");
        alert.setHeaderText("Remove " + selectedUser.getFullName() + " from friends?");
        alert.setContentText("You can send a friend request again later.");

        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                new Thread(() -> {
                    boolean success = clientRMI.removeFriend(selectedUser.getUserId());
                    Platform.runLater(() -> {
                        if (success) {
                            showStatus("Friend removed");
                            notificationManager.showMessageNotification(
                                "Friend Removed",
                                selectedUser.getFullName() + " has been removed from your friends"
                            );
                            // Update chat header buttons
                            updateChatHeaderButtons(selectedUser);
                            // Refresh list
                            if (friendsTabButton.isSelected()) {
                                loadFriends();
                            } else {
                                loadAllUsers();
                            }
                        } else {
                            showStatus("Failed to remove friend");
                        }
                    });
                }).start();
            }
        });
    }

    @FXML
    private void handleAddFriendInChat() {
        if (selectedUser == null) {
            showStatus("Please select a user first");
            return;
        }
        
        new Thread(() -> {
            boolean success = clientRMI.sendFriendRequestByEmail(selectedUser.getEmail());
            Platform.runLater(() -> {
                if (success) {
                    showStatus("Friend request sent to " + selectedUser.getFullName());
                    // Show notification popup
                    notificationManager.showMessageNotification(
                        "Friend Request Sent",
                        "Your friend request has been sent to " + selectedUser.getFullName()
                    );
                    // Update button to show "Request Sent"
                    addFriendChatButton.setText("Request Sent");
                    addFriendChatButton.setDisable(true);
                    addFriendChatButton.setStyle("-fx-background-color: #9E9E9E;");
                } else {
                    showStatus("Failed to send friend request.");
                    notificationManager.showSystemNotification(
                        "Failed",
                        "Could not send friend request. User may not exist or you're already friends.",
                        NotificationManager.NotificationType.ERROR
                    );
                }
            });
        }).start();
    }

    @FXML
    private void handleUnblockUserInChat() {
        if (selectedUser == null) {
            showStatus("Please select a user first");
            return;
        }

        new Thread(() -> {
            boolean success = clientRMI.unblockUser(selectedUser.getUserId());
            Platform.runLater(() -> {
                if (success) {
                    showStatus("User unblocked");
                    // Re-enable messaging
                    sendButton.setDisable(false);
                    fileButton.setDisable(false);
                    messageInput.setDisable(false);
                    messageInput.setPromptText("Type a message...");
                    notificationManager.showMessageNotification(
                        "User Unblocked",
                        selectedUser.getFullName() + " has been unblocked"
                    );
                    // Update chat header buttons
                    updateChatHeaderButtons(selectedUser);
                    // Refresh list based on current tab
                    if (friendsTabButton.isSelected()) {
                        loadFriends();
                    } else {
                        loadAllUsers();
                    }
                } else {
                    showStatus("Failed to unblock user");
                }
            });
        }).start();
    }


    @FXML
    private void handleSendFile() {
        if (selectedUser != null) {
            FileTransferDialog dialog = new FileTransferDialog(selectedUser.getUserId(), null);

            // ⭐ Reload messages after dialog closes
            dialog.setOnHidden(event -> {
                new Thread(() -> {
                    try {
                        Thread.sleep(500); // Wait for server to finalize
                        Platform.runLater(() -> {
                            loadMessages(); // This now includes files!
                            showStatus("✓ File uploaded and displayed");
                        });
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }).start();
            });

            dialog.showAndWait();
        } else {
            showStatus("Please select a user first");
        }
    }

    private void startAutoRefresh() {
        refreshTimer = new Timer(true);
        refreshTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> {
                    if (selectedUser == null) {
                        // No selection, safe to refresh list
                        if (friendsTabButton.isSelected()) {
                            loadFriends();
                        } else {
                            loadAllUsers();
                        }
                        loadGroups();
                    } else {
                        // ⭐ ONLY refresh if user is at bottom (not scrolling through history)
                        if (!isUserScrolling) {
                            updateUserStatusInList(selectedUser);
                            loadMessages(); // Will preserve scroll position
                        }
                    }

                    updateFriendRequestsButton();
                    updateUnreadCount();
                });
            }
        }, 3000, 3000);
    }
    
    @FXML
    private void handleCreateGroup() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Create New Group");
        dialog.setHeaderText("Create a new group chat");
        dialog.setContentText("Group name:");

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(groupName -> {
            if (!groupName.trim().isEmpty()) {
                createGroup(groupName.trim());
            }
        });
    }

    private void createGroup(String groupName) {
        new Thread(() -> {
            try {
                Group group = new Group(groupName, currentUser.getUserId());
                boolean success = groupService.createGroup(group);

                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Group created: " + groupName);
                        loadGroups();
                        // Open the newly created group in group window
                        for (Group g : groupListView.getItems()) {
                            if (g.getGroupName().equals(groupName)) {
                                handleGroups(g);
                                break;
                            }
                        }
                    } else {
                        showStatus("Failed to create group");
                    }
                });

            } catch (Exception e) {
                LoggerUtil.error("Error creating group", e);
                Platform.runLater(() -> showStatus("Error creating group"));
            }
        }).start();
    }

    @FXML
    private void handleGroups() {
        handleGroups(null);
    }
    
    private void handleGroups(Group selectedGroup) {
        try {
            stopAutoRefresh();

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/example/danbainoso/client/ui/group.fxml"));
            Parent root = loader.load();

            // Get the controller and set selected group if provided
            GroupController controller = loader.getController();
            if (selectedGroup != null) {
                // Set the selected group after a short delay to ensure groups are loaded
                Platform.runLater(() -> {
                    try {
                        Thread.sleep(300); // Wait for groups to load
                        controller.setSelectedGroup(selectedGroup);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }

            Stage stage = (Stage) logoutButton.getScene().getWindow();
            stage.setScene(new Scene(root, 900, 600));
            stage.setTitle("DanBaiNoSo Chat - Groups");

        } catch (IOException e) {
            LoggerUtil.error("Error opening group window", e);
            showStatus("Failed to open groups");
        }
    }

    private void updateUserStatusInList(User selectedUser) {
        // Refresh user status from server without clearing list
        new Thread(() -> {
            try {
                // Get fresh user data
                List<User> allUsers = clientRMI.getAllUsers();
                User freshUser = allUsers.stream()
                    .filter(u -> u.getUserId() == selectedUser.getUserId())
                    .findFirst()
                    .orElse(null);
                
                if (freshUser != null) {
                    Platform.runLater(() -> {
                        // Update user in list
                        for (int i = 0; i < userListView.getItems().size(); i++) {
                            User listUser = userListView.getItems().get(i);
                            if (listUser.getUserId() == freshUser.getUserId()) {
                                // Update online status
                                listUser.setStatus(freshUser.getStatus());
                                // Update selected user if it's the same
                                if (this.selectedUser != null && this.selectedUser.getUserId() == freshUser.getUserId()) {
                                    this.selectedUser.setStatus(freshUser.getStatus());
                                    chatStatusLabel.setText(freshUser.isOnline() ? "Online" : "Offline");
                                }
                                // Force refresh of that cell only
                                userListView.refresh();
                                break;
                            }
                        }
                    });
                }
            } catch (Exception e) {
                LoggerUtil.error("Error updating user status", e);
            }
        }).start();
    }

    private void stopAutoRefresh() {
        if (refreshTimer != null) {
            refreshTimer.cancel();
        }

        // Disconnect WebSocket
        if (webSocketClient != null && webSocketClient.isOpen()) {
            webSocketClient.close();
        }
    }

    private void updateUnreadCount() {
        new Thread(() -> {
            int count = clientRMI.getUnreadMessageCount();
            Platform.runLater(() -> {
                unreadCountLabel.setText(count + " unread messages");
            });
        }).start();
    }

    private void showStatus(String message) {
        bottomStatusLabel.setText(message);

        // Reset after 3 seconds
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> bottomStatusLabel.setText("Ready"));
            }
        }, 3000);
    }

    private void scrollToBottom() {
        Platform.runLater(() -> {
            // Đợi layout cập nhật xong mới cuộn
            messageScrollPane.layout();
            messageScrollPane.setVvalue(1.0d);
        });
    }
}