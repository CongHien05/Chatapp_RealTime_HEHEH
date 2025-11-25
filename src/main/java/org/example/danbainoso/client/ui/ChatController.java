package org.example.danbainoso.client.ui;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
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

    @FXML private Button sendButton;
    @FXML private Button videoCallButton;
    @FXML private Button refreshButton;
    @FXML private Button logoutButton;
    @FXML private Button fileButton;

    private ClientRMI clientRMI;
    private User currentUser;
    private User selectedUser;
    private Timer refreshTimer;
    private WebSocketClient webSocketClient;
    private CallNotificationHandler callHandler;
    private NotificationManager notificationManager;

    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm");
    private Map<String, Object> data;
    private FileService fileService;


    private void connectFileService() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getHostConfig(), 1099);
            fileService = (FileService) registry.lookup("FileService");
            LoggerUtil.info("✓ Connected to FileService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to FileService", e);
        }
    }

    @FXML
    public void initialize() {
        connectWebSocket();
        connectFileService(); // ⭐ ADD THIS
        connectFileService(); // ⭐ Add this
        clientRMI = ClientRMI.getInstance();
        currentUser = clientRMI.getCurrentUser();

        if (currentUser == null) {
            LoggerUtil.error("No user logged in!");
            return;
        }

        // Set current user info
        currentUserLabel.setText("Welcome, " + currentUser.getFullName());
        statusLabel.setText("Online • " + currentUser.getUsername());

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

        // Load users
        loadUsers();

        // Setup search
        searchField.textProperty().addListener((obs, old, newVal) -> filterUsers(newVal));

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

        // Update unread count
        updateUnreadCount();
    }

    private void connectWebSocket() {
        try {
            String wsUri = "ws://"+ Config.getHostConfig()+ ":8887";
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
        messageBox.setPadding(new Insets(5));
        messageBox.setAlignment(isSentByMe ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);

        VBox bubble = new VBox(8);
        bubble.setPadding(new Insets(12));
        bubble.setMaxWidth(350);
        bubble.setStyle(isSentByMe ?
                "-fx-background-color: #2196F3; -fx-background-radius: 15; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.2), 5, 0, 0, 2);" :
                "-fx-background-color: #e0e0e0; -fx-background-radius: 15; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.15), 5, 0, 0, 2);");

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

        // Download button (only show for received files)
        if (!isSentByMe) {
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
        } else {
            bubble.getChildren().add(fileHeader);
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
        scrollToBottom();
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

        // Show notification
        notificationManager.showMessageNotification(senderName, preview);

        // If chatting with this user, refresh messages
        if (selectedUser != null && selectedUser.getUserId() == senderId) {
            loadMessages();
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
        loadUsers();

        // Show notification if it's a friend
        // (In real app, check if user is in friend list)
    }

    private void handleGroupMessageNotification(java.util.Map<String, Object> data) {
        int groupId = ((Double) data.get("groupId")).intValue();
        String senderName = (String) data.get("senderName");
        String preview = (String) data.get("preview");

        // Show notification
        notificationManager.showGroupNotification("Group", senderName, preview);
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

                    container.getChildren().addAll(statusDot, userInfo);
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
    }

    private void loadUsers() {
        new Thread(() -> {
            List<User> users = clientRMI.getAllUsers();

            Platform.runLater(() -> {
                userListView.getItems().clear();
                users.stream()
                        .filter(u -> u.getUserId() != currentUser.getUserId())
                        .forEach(userListView.getItems()::add);

                bottomStatusLabel.setText("Loaded " + userListView.getItems().size() + " users");
            });
        }).start();
    }

    private void filterUsers(String searchText) {
        if (searchText == null || searchText.trim().isEmpty()) {
            loadUsers();
            return;
        }

        String search = searchText.toLowerCase();
        new Thread(() -> {
            List<User> users = clientRMI.getAllUsers();

            Platform.runLater(() -> {
                userListView.getItems().clear();
                users.stream()
                        .filter(u -> u.getUserId() != currentUser.getUserId())
                        .filter(u -> u.getFullName().toLowerCase().contains(search) ||
                                u.getUsername().toLowerCase().contains(search))
                        .forEach(userListView.getItems()::add);
            });
        }).start();
    }

    private void selectUser(User user) {
        selectedUser = user;
        chatWithLabel.setText(user.getFullName());
        chatStatusLabel.setText(user.isOnline() ? "Online" : "Offline");

        sendButton.setDisable(false);
        fileButton.setDisable(false);
        videoCallButton.setDisable(!user.isOnline());

        TypingIndicatorManager.getInstance().clearAll(); // <-- Dòng mới
        selectedUser = user;

        // Load messages
        loadMessages();
    }

    private void loadMessages() {
        if (selectedUser == null) return;

        new Thread(() -> {
            // Load regular messages
            List<Message> messages = clientRMI.getMessages(selectedUser.getUserId(), 50);

            // Load files
            List<FileTransfer> files = clientRMI.getFilesBetweenUsers(selectedUser.getUserId(), 50);

            Platform.runLater(() -> {
                messageContainer.getChildren().clear();

                // Create a combined timeline of messages and files
                List<TimelineItem> timeline = new ArrayList<>();

                // Add messages to timeline
                for (Message msg : messages) {
                    timeline.add(new TimelineItem(msg.getCreatedAt(), msg, null));
                }

                // Add files to timeline
                for (FileTransfer file : files) {
                    timeline.add(new TimelineItem(file.getUploadedAt(), null, file));
                }

                // Sort by timestamp (oldest first)
                timeline.sort((a, b) -> a.timestamp.compareTo(b.timestamp));

                // Display items in chronological order
                for (TimelineItem item : timeline) {
                    if (item.message != null) {
                        addMessageToUI(item.message);
                    } else if (item.file != null) {
                        addFileTransferToUI(item.file);
                    }
                }

                scrollToBottom();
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
        messageBox.setPadding(new Insets(5));

        if (isSentByMe) {
            messageBox.setAlignment(Pos.CENTER_RIGHT);
        } else {
            messageBox.setAlignment(Pos.CENTER_LEFT);
        }

        // Message bubble
        VBox bubble = new VBox(5);
        bubble.setPadding(new Insets(10));
        bubble.setMaxWidth(400);

        if (isSentByMe) {
            bubble.setStyle("-fx-background-color: #2196F3; -fx-background-radius: 15; -fx-padding: 10;");
        } else {
            bubble.setStyle("-fx-background-color: #e0e0e0; -fx-background-radius: 15; -fx-padding: 10;");
        }

        // Message content
        Label contentLabel = new Label(message.getContent());
        contentLabel.setWrapText(true);
        contentLabel.setStyle(isSentByMe ? "-fx-text-fill: white;" : "-fx-text-fill: black;");
        contentLabel.setFont(Font.font("System", 13));

        // Timestamp
        String timeStr = message.getCreatedAt() != null ?
                message.getCreatedAt().toLocalDateTime().format(TIME_FORMATTER) : "Now";
        Label timeLabel = new Label(timeStr);
        timeLabel.setStyle(isSentByMe ? "-fx-text-fill: #E3F2FD;" : "-fx-text-fill: #666;");
        timeLabel.setFont(Font.font("System", 10));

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
                                loadMessages(); // Refresh to show updated reactions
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
                            loadMessages(); // Refresh to show new reaction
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
        if (selectedUser == null) {
            showStatus("Please select a user first");
            return;
        }

        String content = messageInput.getText().trim();
        if (content.isEmpty()) {
            return;
        }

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
                    showStatus("Failed to send message");
                }
            });
        }).start();
    }

    @FXML
    private void handleRefresh() {
        loadUsers();
        if (selectedUser != null) {
            loadMessages();
        }
        updateUnreadCount();
        showStatus("Refreshed");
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
    private void handleGroups() {
        try {
            stopAutoRefresh();

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/example/danbainoso/client/ui/group.fxml"));
            Parent root = loader.load();

            Stage stage = (Stage) logoutButton.getScene().getWindow();
            stage.setScene(new Scene(root, 900, 600));
            stage.setTitle("DanBaiNoSo Chat - Groups");

        } catch (IOException e) {
            LoggerUtil.error("Error opening group window", e);
            showStatus("Failed to open groups");
        }
    }

    @FXML
    private void handleSendFile() {
        if (selectedUser == null) {
            showStatus("Please select a user first");
            return;
        }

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
    }

    private void startAutoRefresh() {
        refreshTimer = new Timer(true);
        refreshTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> {
                    if (selectedUser != null) {
                        // Silently refresh messages
                        loadMessages();
                    }
                    updateUnreadCount();
                });
            }
        }, 3000, 3000); // Every 3 seconds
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
        messageScrollPane.setVvalue(1.0);
    }
}