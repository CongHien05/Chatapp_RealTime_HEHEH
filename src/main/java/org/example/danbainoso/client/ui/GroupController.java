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
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.example.danbainoso.client.ClientRMI;
import org.example.danbainoso.client.WebSocketClient;
import org.example.danbainoso.shared.FileService;
import org.example.danbainoso.shared.models.FileTransfer;
import org.example.danbainoso.shared.models.Group;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.File;
import java.io.IOException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

public class GroupController {

    @FXML private Label groupCountLabel;
    @FXML private Label groupNameLabel;
    // @FXML private Label memberCountLabel; // Removed - member count only shows in Members dialog
    @FXML private Label statusLabel;
    @FXML private Label typingStatusLabel;
    @FXML private Label unreadCountLabel;
    
    @FXML private ListView<Group> groupListView;
    @FXML private TextField searchField;
    
    @FXML private VBox messageContainer;
    @FXML private ScrollPane messageScrollPane;
    @FXML private TextArea messageInput;
    
    @FXML private Button sendButton;
    @FXML private Button fileButton;
    @FXML private Button manageMembersButton;
    @FXML private Button leaveGroupButton;
    @FXML private Button createGroupButton;
    @FXML private Button addMemberButton;
    @FXML private Button updateGroupButton;
    @FXML private Button deleteGroupButton;
    
    private ClientRMI clientRMI;
    private User currentUser;
    private Group selectedGroup;
    private org.example.danbainoso.shared.GroupService groupService;
    private FileService fileService;
    private Timer refreshTimer;
    private String currentUserRole;
    private WebSocketClient webSocketClient;
    
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    
    @FXML
    public void initialize() {
        clientRMI = ClientRMI.getInstance();
        currentUser = clientRMI.getCurrentUser();
        
        if (currentUser == null) {
            LoggerUtil.error("Current user is null");
            return;
        }
        
        connectGroupService();
        connectFileService();
        connectWebSocket();
        setupGroupList();
        loadGroups();
        
        // Search field listener
        searchField.textProperty().addListener((obs, old, newVal) -> filterGroups(newVal));
        
        // Setup message input
        messageInput.setOnKeyPressed(event -> {
            if (event.getCode().toString().equals("ENTER") && event.isShiftDown()) {
                // Shift+Enter for new line (default behavior)
            } else if (event.getCode().toString().equals("ENTER")) {
                event.consume();
                handleSendMessage();
            }
        });
        messageInput.textProperty().addListener((obs, old, newVal) -> {
            sendButton.setDisable(newVal == null || newVal.trim().isEmpty() || selectedGroup == null);
        });
        
        // Initialize typing indicator
        if (typingStatusLabel != null) {
            typingStatusLabel.setVisible(false);
        }
        
        // Initialize unread count
        if (unreadCountLabel != null) {
            unreadCountLabel.setText("0 unread messages");
        }
        
        // Initialize buttons - all visible but disabled until group is selected
        addMemberButton.setDisable(true);
        updateGroupButton.setDisable(true);
        deleteGroupButton.setDisable(true);
        manageMembersButton.setDisable(true);
        leaveGroupButton.setDisable(true);
        
        // Start auto refresh
        startAutoRefresh();
    }
    
    private void connectGroupService() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            groupService = (org.example.danbainoso.shared.GroupService) registry.lookup("GroupService");
            LoggerUtil.info("✓ Connected to GroupService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to GroupService", e);
        }
    }
    
    private void connectFileService() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            fileService = (FileService) registry.lookup("FileService");
            LoggerUtil.info("✓ Connected to FileService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to FileService", e);
        }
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
            if (currentUser != null) {
                webSocketClient.register(currentUser.getUserId());
            }
            
            LoggerUtil.info("✓ WebSocket connected for group chat");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect WebSocket", e);
        }
    }
    
    private void handleWebSocketMessage(Map<String, Object> data) {
        try {
            String type = (String) data.get("type");
            LoggerUtil.info("📨 GroupController received WebSocket message type: {}", type);
            
            if ("group_message".equals(type)) {
                handleGroupMessageNotification(data);
            } else if ("new_file".equals(type) && data.get("groupId") != null) {
                handleGroupFileNotification(data);
            } else if ("typing".equals(type) && data.get("groupId") != null) {
                handleTypingNotification(data);
            } else if ("member_left".equals(type)) {
                LoggerUtil.info("🚪 Handling member_left notification");
                handleMemberLeftNotification(data);
            } else if ("member_added".equals(type)) {
                LoggerUtil.info("➕ Handling member_added notification");
                handleMemberAddedNotification(data);
            }
        } catch (Exception e) {
            LoggerUtil.error("Error handling WebSocket message", e);
        }
    }
    
    private void handleMemberLeftNotification(Map<String, Object> data) {
        try {
            int groupId = ((Double) data.get("groupId")).intValue();
            String userName = (String) data.get("userName");
            
            if (selectedGroup != null && selectedGroup.getGroupId() == groupId) {
                Platform.runLater(() -> {
                    // Show notification
                    showStatus(userName + " đã rời khỏi nhóm");
                    
                    // Refresh member count
                    refreshMemberCount();
                    
                    // Reload messages to show system message from database
                    loadGroupMessages();
                });
            }
        } catch (Exception e) {
            LoggerUtil.error("Error handling member left notification", e);
        }
    }
    
    private void handleMemberAddedNotification(Map<String, Object> data) {
        try {
            int groupId = ((Double) data.get("groupId")).intValue();
            String userName = (String) data.get("userName");
            
            LoggerUtil.info("➕ Member added notification: {} in group {}", userName, groupId);
            
            if (selectedGroup != null && selectedGroup.getGroupId() == groupId) {
                LoggerUtil.info("➕ Current group matches, reloading...");
                Platform.runLater(() -> {
                    // Show notification
                    showStatus(userName + " đã tham gia nhóm");
                    
                    // Refresh member count
                    refreshMemberCount();
                    
                    // Reload messages to show system message from database
                    loadGroupMessages();
                });
            } else {
                LoggerUtil.info("➕ Current group doesn't match (current: {}, notification: {})", 
                        selectedGroup != null ? selectedGroup.getGroupId() : "null", groupId);
            }
        } catch (Exception e) {
            LoggerUtil.error("Error handling member added notification", e);
        }
    }
    
    private void addSystemMessage(String message) {
        HBox messageBox = new HBox();
        messageBox.setPadding(new Insets(8, 0, 8, 0));
        messageBox.setAlignment(Pos.CENTER);
        
        Label systemLabel = new Label(message);
        systemLabel.setStyle(
            "-fx-background-color: rgba(0, 0, 0, 0.05); " +
            "-fx-background-radius: 12; " +
            "-fx-padding: 6 16; " +
            "-fx-font-size: 12; " +
            "-fx-text-fill: #65676B; " +
            "-fx-font-weight: normal;"
        );
        
        messageBox.getChildren().add(systemLabel);
        messageContainer.getChildren().add(messageBox);
        scrollToBottom();
    }
    
    private void handleGroupMessageNotification(Map<String, Object> data) {
        int groupId = ((Double) data.get("groupId")).intValue();
        if (selectedGroup != null && selectedGroup.getGroupId() == groupId) {
            Platform.runLater(() -> loadGroupMessages());
        }
    }
    
    private void handleGroupFileNotification(Map<String, Object> data) {
        int groupId = ((Double) data.get("groupId")).intValue();
        if (selectedGroup != null && selectedGroup.getGroupId() == groupId) {
            Platform.runLater(() -> loadGroupMessages());
        }
    }
    
    private void handleTypingNotification(Map<String, Object> data) {
        try {
            int groupId = ((Double) data.get("groupId")).intValue();
            int senderId = ((Double) data.get("senderId")).intValue();
            String senderName = (String) data.get("senderName");
            
            if (selectedGroup != null && selectedGroup.getGroupId() == groupId && senderId != currentUser.getUserId()) {
                Platform.runLater(() -> {
                    if (typingStatusLabel != null) {
                        typingStatusLabel.setText(senderName + " is typing...");
                        typingStatusLabel.setVisible(true);
                        
                        new Timer().schedule(new TimerTask() {
                            @Override
                            public void run() {
                                Platform.runLater(() -> {
                                    if (typingStatusLabel != null) {
                                        typingStatusLabel.setVisible(false);
                                    }
                                });
                            }
                        }, 3000);
                    }
                });
            }
        } catch (Exception e) {
            LoggerUtil.error("Error handling typing notification", e);
        }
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
                        selectGroup(newGroup);
                    }
                }
        );
    }
    
    private void loadGroups() {
        if (groupService == null) return;
        
        new Thread(() -> {
            try {
                List<Group> groups = groupService.getUserGroups(currentUser.getUserId());
                
                Platform.runLater(() -> {
                    Group selected = groupListView.getSelectionModel().getSelectedItem();
                    int selectedId = selected != null ? selected.getGroupId() : -1;
                    
                    groupListView.getItems().clear();
                    groupListView.getItems().addAll(groups);
                    
                    groupCountLabel.setText(groups.size() + " groups");
                    
                    boolean found = false;
                    if (selectedId > 0) {
                        // Try to restore previous selection
                        for (int i = 0; i < groupListView.getItems().size(); i++) {
                            if (groupListView.getItems().get(i).getGroupId() == selectedId) {
                                groupListView.getSelectionModel().select(i);
                                found = true;
                                break;
                            }
                        }
                    }
                    
                    // If no group was selected before or selected group not found, select first group
                    if (!found && !groups.isEmpty()) {
                        // Select first group - listener will automatically call selectGroup()
                        groupListView.getSelectionModel().select(0);
                    } else if (groups.isEmpty()) {
                        // No groups available - clear selection
                        selectedGroup = null;
                        groupNameLabel.setText("No groups yet");
                        // memberCountLabel.setText("Create a new group to get started"); // Removed
                        sendButton.setDisable(true);
                        fileButton.setDisable(true);
                        manageMembersButton.setDisable(true);
                        leaveGroupButton.setDisable(true);
                        addMemberButton.setDisable(true);
                        updateGroupButton.setDisable(true);
                        deleteGroupButton.setDisable(true);
                        messageContainer.getChildren().clear();
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error loading groups", e);
            }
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
                        .collect(Collectors.toList());
                
                Platform.runLater(() -> {
                    Group selected = groupListView.getSelectionModel().getSelectedItem();
                    int selectedId = selected != null ? selected.getGroupId() : -1;
                    
                    groupListView.getItems().clear();
                    groupListView.getItems().addAll(filtered);
                    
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
    
    public void setSelectedGroup(Group group) {
        if (group != null) {
            for (int i = 0; i < groupListView.getItems().size(); i++) {
                if (groupListView.getItems().get(i).getGroupId() == group.getGroupId()) {
                    groupListView.getSelectionModel().select(i);
                    selectGroup(group);
                    break;
                }
            }
        }
    }
    
    private void selectGroup(Group group) {
        selectedGroup = group;
        groupNameLabel.setText(group.getGroupName());
        // memberCountLabel.setText(group.getMemberCount() + " members"); // Removed
        
        sendButton.setDisable(false);
        fileButton.setDisable(false);
        manageMembersButton.setDisable(false);
        leaveGroupButton.setDisable(false);
        
        if (typingStatusLabel != null) {
            typingStatusLabel.setVisible(false);
        }
        
        checkUserRoleAndSetPermissions();
        loadGroupMessages();
    }
    
    private void checkUserRoleAndSetPermissions() {
        if (selectedGroup == null || groupService == null) {
            // No group selected - disable admin buttons
            Platform.runLater(() -> {
                addMemberButton.setDisable(true);
                updateGroupButton.setDisable(true);
                deleteGroupButton.setDisable(true);
            });
            return;
        }
        
        new Thread(() -> {
            try {
                String role = groupService.getMemberRole(selectedGroup.getGroupId(), currentUser.getUserId());
                Platform.runLater(() -> {
                    currentUserRole = role;
                    boolean isAdmin = "admin".equals(currentUserRole);
                    
                    // Buttons always visible, but disabled if not admin
                    addMemberButton.setDisable(!isAdmin);
                    updateGroupButton.setDisable(!isAdmin);
                    deleteGroupButton.setDisable(!isAdmin);
                });
            } catch (Exception e) {
                LoggerUtil.error("Error checking user role", e);
                Platform.runLater(() -> {
                    // On error, disable admin buttons
                    addMemberButton.setDisable(true);
                    updateGroupButton.setDisable(true);
                    deleteGroupButton.setDisable(true);
                });
            }
        }).start();
    }
    
    private void loadGroupMessages() {
        if (selectedGroup == null || groupService == null) return;
        
        new Thread(() -> {
            try {
                List<Message> messages = groupService.getGroupMessages(selectedGroup.getGroupId(), 50);
                List<FileTransfer> files = fileService != null ? 
                    fileService.getGroupFiles(selectedGroup.getGroupId(), 50) : new ArrayList<>();
                
                Platform.runLater(() -> {
                    // Save scroll position
                    double currentVValue = messageScrollPane.getVvalue();
                    boolean isAtBottom = currentVValue >= 0.9 || messageContainer.getChildren().isEmpty();
                    
                    messageContainer.getChildren().clear();
                    
                    // Merge messages and files by timestamp
                    List<TimelineItem> timeline = new ArrayList<>();
                    for (Message msg : messages) {
                        timeline.add(new TimelineItem(msg.getCreatedAt(), msg, null));
                    }
                    for (FileTransfer file : files) {
                        timeline.add(new TimelineItem(file.getUploadedAt(), null, file));
                    }
                    timeline.sort(Comparator.comparing(item -> item.timestamp));
                    
                    // Add date labels and messages/files
                    LocalDate lastDate = null;
                    for (TimelineItem item : timeline) {
                        LocalDate itemDate = item.timestamp.toLocalDateTime().toLocalDate();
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
                    
                    // Restore scroll position
                    messageContainer.applyCss();
                    messageContainer.layout();
                    if (isAtBottom) {
                        scrollToBottom();
                    } else {
                        messageScrollPane.setVvalue(currentVValue);
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error loading group messages", e);
            }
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
    
    private void addDateLabel(LocalDate date) {
        Label dateLabel = new Label(date.format(DATE_FORMATTER));
        dateLabel.setStyle("-fx-background-color: #e0e0e0; -fx-background-radius: 10; -fx-padding: 5 15; -fx-font-size: 11; -fx-text-fill: #666;");
        dateLabel.setAlignment(Pos.CENTER);
        
        HBox dateBox = new HBox();
        dateBox.setAlignment(Pos.CENTER);
        dateBox.setPadding(new Insets(10, 0, 10, 0));
        dateBox.getChildren().add(dateLabel);
        
        messageContainer.getChildren().add(dateBox);
    }
    
    private void addMessageToUI(Message message) {
        // Check if this is a system message
        if (message.getMessageType() != null && message.getMessageType() == Message.MessageType.SYSTEM) {
            addSystemMessage(message.getContent());
            return;
        }
        
        boolean isSentByMe = message.getSenderId() == currentUser.getUserId();
        
        HBox messageBox = new HBox();
        messageBox.setPadding(new Insets(5));
        messageBox.setAlignment(isSentByMe ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        
        VBox bubble = new VBox(5);
        bubble.setPadding(new Insets(10));
        bubble.setMaxWidth(400);
        bubble.setStyle(isSentByMe ?
                "-fx-background-color: #2196F3; -fx-background-radius: 15; -fx-padding: 10;" :
                "-fx-background-color: #e0e0e0; -fx-background-radius: 15; -fx-padding: 10;");
        
        String senderName = message.getSenderName();
        if (senderName != null && !senderName.trim().isEmpty() && !isSentByMe) {
            Label senderLabel = new Label(senderName);
            senderLabel.setStyle("-fx-text-fill: #1976D2; -fx-font-weight: bold; -fx-font-size: 11;");
            bubble.getChildren().add(senderLabel);
        }
        
        Label contentLabel = new Label(message.getContent());
        contentLabel.setWrapText(true);
        contentLabel.setStyle(isSentByMe ? "-fx-text-fill: white;" : "-fx-text-fill: black;");
        contentLabel.setFont(Font.font("System", 13));
        
        String timeStr = message.getCreatedAt() != null ?
                message.getCreatedAt().toLocalDateTime().format(TIME_FORMATTER) : "Now";
        Label timeLabel = new Label(timeStr);
        timeLabel.setStyle(isSentByMe ? "-fx-text-fill: #E3F2FD;" : "-fx-text-fill: #666;");
        timeLabel.setFont(Font.font("System", 10));
        
        bubble.getChildren().addAll(contentLabel, timeLabel);
        messageBox.getChildren().add(bubble);
        messageContainer.getChildren().add(messageBox);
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
        
        // Sender name for group files
        String senderName = fileTransfer.getSenderName();
        if (senderName != null && !senderName.trim().isEmpty() && !isSentByMe) {
            Label senderLabel = new Label(senderName);
            senderLabel.setStyle("-fx-text-fill: #1976D2; -fx-font-weight: bold; -fx-font-size: 11;");
            bubble.getChildren().add(senderLabel);
        }
        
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
    }
    
    private void downloadFile(FileTransfer fileTransfer) {
        javafx.stage.FileChooser fileChooser = new javafx.stage.FileChooser();
        fileChooser.setTitle("Save File");
        fileChooser.setInitialFileName(fileTransfer.getFileName());
        
        String fileName = fileTransfer.getFileName();
        if (fileName.contains(".")) {
            String extension = fileName.substring(fileName.lastIndexOf("."));
            fileChooser.getExtensionFilters().add(
                    new javafx.stage.FileChooser.ExtensionFilter(
                            extension.toUpperCase() + " Files",
                            "*" + extension
                    )
            );
        }
        
        File saveLocation = fileChooser.showSaveDialog(messageInput.getScene().getWindow());
        
        if (saveLocation != null) {
            new Thread(() -> {
                try {
                    boolean success = clientRMI.downloadFile(
                            fileTransfer.getFileId(),
                            saveLocation,
                            (current, total, progress) -> {
                                Platform.runLater(() -> {
                                    // Could add progress bar here if needed
                                });
                            }
                    );
                    
                    Platform.runLater(() -> {
                        if (success) {
                            showStatus("✓ Downloaded: " + fileTransfer.getFileName());
                        } else {
                            showStatus("✗ Download failed");
                        }
                    });
                } catch (Exception e) {
                    LoggerUtil.error("Error downloading file", e);
                    Platform.runLater(() -> showStatus("✗ Download error"));
                }
            }).start();
        }
    }
    
    @FXML
    private void handleSendMessage() {
        String content = messageInput.getText().trim();
        if (content.isEmpty() || selectedGroup == null || groupService == null) return;
        
        sendButton.setDisable(true);
        
        new Thread(() -> {
            try {
                Message message = new Message();
                message.setSenderId(currentUser.getUserId());
                message.setGroupId(selectedGroup.getGroupId());
                message.setContent(content);
                
                boolean success = groupService.sendGroupMessage(message);
                
                Platform.runLater(() -> {
                    sendButton.setDisable(false);
                    
                    if (success) {
                        message.setCreatedAt(new Timestamp(System.currentTimeMillis()));
                        message.setSenderName(currentUser.getFullName());
                        addMessageToUI(message);
                        messageInput.clear();
                        scrollToBottom();
                        showStatus("Message sent");
                    } else {
                        showStatus("Failed to send message");
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error sending group message", e);
                Platform.runLater(() -> {
                    sendButton.setDisable(false);
                    showStatus("Error sending message");
                });
            }
        }).start();
    }
    
    @FXML
    private void handleSendFile() {
        if (selectedGroup != null) {
            FileTransferDialog dialog = new FileTransferDialog(0, selectedGroup.getGroupId());
            
            dialog.setOnHidden(event -> {
                new Thread(() -> {
                    try {
                        Thread.sleep(500); // Wait for server to finalize
                        Platform.runLater(() -> {
                            loadGroupMessages();
                            showStatus("✓ File uploaded and displayed");
                        });
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }).start();
            });
            
            dialog.showAndWait();
        } else {
            showStatus("Please select a group first");
        }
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
                        for (Group g : groupListView.getItems()) {
                            if (g.getGroupName().equals(groupName)) {
                                selectGroup(g);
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
    private void handleManageMembers() {
        if (selectedGroup == null || groupService == null) return;
        
        try {
            Stage dialogStage = new Stage();
            dialogStage.setTitle("Group Members");
            dialogStage.initModality(Modality.WINDOW_MODAL);
            dialogStage.initOwner(manageMembersButton.getScene().getWindow());
            
            VBox root = new VBox(10);
            root.setPadding(new Insets(15));
            
            Label titleLabel = new Label("Members of " + selectedGroup.getGroupName());
            titleLabel.setStyle("-fx-font-size: 16; -fx-font-weight: bold;");
            root.getChildren().add(titleLabel);
            
            ListView<User> membersList = new ListView<>();
            membersList.setPrefHeight(300);
            
            new Thread(() -> {
                try {
                    List<User> members = groupService.getGroupMembers(selectedGroup.getGroupId());
                    Platform.runLater(() -> {
                        membersList.getItems().addAll(members);
                        
                        membersList.setCellFactory(param -> new ListCell<>() {
                            @Override
                            protected void updateItem(User user, boolean empty) {
                                super.updateItem(user, empty);
                                if (empty || user == null) {
                                    setText(null);
                                    setGraphic(null);
                                } else {
                                    HBox container = new HBox(10);
                                    container.setPadding(new Insets(8));
                                    container.setAlignment(Pos.CENTER_LEFT);
                                    
                                    VBox userInfo = new VBox(2);
                                    Label nameLabel = new Label(user.getFullName());
                                    nameLabel.setFont(Font.font("System", FontWeight.BOLD, 13));
                                    Label emailLabel = new Label(user.getEmail());
                                    emailLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11;");
                                    userInfo.getChildren().addAll(nameLabel, emailLabel);
                                    
                                    // Check if user is admin
                                    try {
                                        String role = groupService.getMemberRole(selectedGroup.getGroupId(), user.getUserId());
                                        if ("admin".equals(role)) {
                                            Label roleLabel = new Label("Admin");
                                            roleLabel.setStyle("-fx-text-fill: #FF9800; -fx-font-weight: bold; -fx-font-size: 10;");
                                            userInfo.getChildren().add(roleLabel);
                                        }
                                    } catch (Exception e) {
                                        LoggerUtil.error("Error getting member role", e);
                                    }
                                    
                                    // Remove button (only for admins, and can't remove yourself)
                                    if ("admin".equals(currentUserRole) && user.getUserId() != currentUser.getUserId()) {
                                        Button removeBtn = new Button("Remove");
                                        removeBtn.setStyle("-fx-background-color: #f44336; -fx-text-fill: white; -fx-font-size: 11;");
                                        removeBtn.setOnAction(e -> {
                                            removeMember(user.getUserId());
                                            membersList.getItems().remove(user);
                                        });
                                        container.getChildren().add(removeBtn);
                                    }
                                    
                                    container.getChildren().add(0, userInfo);
                                    Region spacer = new Region();
                                    HBox.setHgrow(spacer, Priority.ALWAYS);
                                    container.getChildren().add(1, spacer);
                                    setGraphic(container);
                                }
                            }
                        });
                    });
                } catch (Exception e) {
                    LoggerUtil.error("Error loading group members", e);
                }
            }).start();
            
            root.getChildren().add(membersList);
            
            Button closeBtn = new Button("Close");
            closeBtn.setOnAction(e -> dialogStage.close());
            root.getChildren().add(closeBtn);
            
            Scene scene = new Scene(root, 400, 400);
            dialogStage.setScene(scene);
            dialogStage.show();
        } catch (Exception e) {
            LoggerUtil.error("Error showing members dialog", e);
        }
    }
    
    @FXML
    private void handleAddMember() {
        if (selectedGroup == null || groupService == null) return;
        showAddMemberDialog();
    }
    
    private void showAddMemberDialog() {
        try {
            Stage dialogStage = new Stage();
            dialogStage.setTitle("Add Member");
            dialogStage.initModality(Modality.WINDOW_MODAL);
            dialogStage.initOwner(addMemberButton.getScene().getWindow());
            
            VBox root = new VBox(10);
            root.setPadding(new Insets(15));
            
            Label titleLabel = new Label("Select a friend to add:");
            titleLabel.setStyle("-fx-font-size: 14; -fx-font-weight: bold;");
            root.getChildren().add(titleLabel);
            
            ListView<User> friendsList = new ListView<>();
            friendsList.setPrefHeight(300);
            
            new Thread(() -> {
                try {
                    List<User> friends = clientRMI.getFriends();
                    List<User> existingMembers = groupService.getGroupMembers(selectedGroup.getGroupId());
                    Set<Integer> memberIds = existingMembers.stream()
                            .map(User::getUserId)
                            .collect(Collectors.toSet());
                    
                    List<User> availableFriends = friends.stream()
                            .filter(f -> !memberIds.contains(f.getUserId()))
                            .collect(Collectors.toList());
                    
                    Platform.runLater(() -> {
                        friendsList.getItems().addAll(availableFriends);
                        
                        if (availableFriends.isEmpty()) {
                            Label emptyLabel = new Label("No friends available to add");
                            emptyLabel.setStyle("-fx-text-fill: #666;");
                            root.getChildren().add(emptyLabel);
                        }
                        
                        friendsList.setCellFactory(param -> new ListCell<>() {
                            @Override
                            protected void updateItem(User user, boolean empty) {
                                super.updateItem(user, empty);
                                if (empty || user == null) {
                                    setText(null);
                                    setGraphic(null);
                                } else {
                                    HBox container = new HBox(10);
                                    container.setPadding(new Insets(8));
                                    
                                    VBox userInfo = new VBox(2);
                                    Label nameLabel = new Label(user.getFullName());
                                    nameLabel.setFont(Font.font("System", FontWeight.BOLD, 13));
                                    Label emailLabel = new Label(user.getEmail());
                                    emailLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11;");
                                    userInfo.getChildren().addAll(nameLabel, emailLabel);
                                    
                                    Button addBtn = new Button("Add");
                                    addBtn.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white;");
                                    addBtn.setOnAction(e -> {
                                        addUserToGroup(user);
                                        dialogStage.close();
                                    });
                                    
                                    container.getChildren().addAll(userInfo, new Region(), addBtn);
                                    setGraphic(container);
                                }
                            }
                        });
                    });
                } catch (Exception e) {
                    LoggerUtil.error("Error loading friends", e);
                }
            }).start();
            
            root.getChildren().add(friendsList);
            
            Button cancelBtn = new Button("Cancel");
            cancelBtn.setOnAction(e -> dialogStage.close());
            root.getChildren().add(cancelBtn);
            
            Scene scene = new Scene(root, 400, 400);
            dialogStage.setScene(scene);
            dialogStage.show();
        } catch (Exception e) {
            LoggerUtil.error("Error showing add member dialog", e);
        }
    }
    
    private void addUserToGroup(User userToAdd) {
        new Thread(() -> {
            try {
                boolean success = groupService.addMember(selectedGroup.getGroupId(), userToAdd.getUserId(), "member");
                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Added " + userToAdd.getFullName() + " to group");
                        refreshMemberCount();
                        loadGroupMessages();
                    } else {
                        showStatus("Failed to add member");
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error adding member", e);
                Platform.runLater(() -> showStatus("Error adding member"));
            }
        }).start();
    }
    
    private void removeMember(int userId) {
        new Thread(() -> {
            try {
                boolean success = groupService.removeMember(selectedGroup.getGroupId(), userId);
                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Member removed");
                        refreshMemberCount();
                        loadGroupMessages(); // Reload to show system message
                    } else {
                        showStatus("Failed to remove member");
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error removing member", e);
                Platform.runLater(() -> showStatus("Error removing member"));
            }
        }).start();
    }
    
    @FXML
    private void handleUpdateGroupName() {
        if (selectedGroup == null || groupService == null) return;
        
        TextInputDialog dialog = new TextInputDialog(selectedGroup.getGroupName());
        dialog.setTitle("Update Group Name");
        dialog.setHeaderText("Change group name");
        dialog.setContentText("New name:");
        
        Optional<String> result = dialog.showAndWait();
        result.ifPresent(newName -> {
            if (!newName.trim().isEmpty() && !newName.trim().equals(selectedGroup.getGroupName())) {
                updateGroupName(newName.trim());
            }
        });
    }
    
    private void updateGroupName(String newName) {
        new Thread(() -> {
            try {
                boolean success = groupService.updateGroupName(selectedGroup.getGroupId(), newName);
                Platform.runLater(() -> {
                    if (success) {
                        selectedGroup.setGroupName(newName);
                        groupNameLabel.setText(newName);
                        loadGroups(); // Refresh list
                        showStatus("Group name updated");
                    } else {
                        showStatus("Failed to update group name");
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error updating group name", e);
                Platform.runLater(() -> showStatus("Error updating group name"));
            }
        }).start();
    }
    
    @FXML
    private void handleDeleteGroup() {
        if (selectedGroup == null || groupService == null) return;
        
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Delete Group");
        alert.setHeaderText("Delete " + selectedGroup.getGroupName() + "?");
        alert.setContentText("This action cannot be undone. All messages and members will be removed.");
        
        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                deleteGroup();
            }
        });
    }
    
    private void deleteGroup() {
        new Thread(() -> {
            try {
                boolean success = groupService.deleteGroup(selectedGroup.getGroupId());
                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Group deleted");
                        selectedGroup = null;
                        groupNameLabel.setText("Select a group");
                        // memberCountLabel.setText(""); // Removed
                        messageContainer.getChildren().clear();
                        sendButton.setDisable(true);
                        fileButton.setDisable(true);
                        manageMembersButton.setDisable(true);
                        leaveGroupButton.setDisable(true);
                        addMemberButton.setDisable(true);
                        updateGroupButton.setDisable(true);
                        deleteGroupButton.setDisable(true);
                        if (typingStatusLabel != null) {
                            typingStatusLabel.setVisible(false);
                        }
                        loadGroups();
                    } else {
                        showStatus("Failed to delete group");
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error deleting group", e);
                Platform.runLater(() -> showStatus("Error deleting group"));
            }
        }).start();
    }
    
    @FXML
    private void handleLeaveGroup() {
        if (selectedGroup == null || groupService == null) return;
        
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Leave Group");
        alert.setHeaderText("Leave " + selectedGroup.getGroupName() + "?");
        alert.setContentText("You will no longer receive messages from this group.");
        
        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                leaveGroup();
            }
        });
    }
    
    private void leaveGroup() {
        new Thread(() -> {
            try {
                boolean success = groupService.removeMember(selectedGroup.getGroupId(), currentUser.getUserId());
                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Left group");
                        selectedGroup = null;
                        groupNameLabel.setText("Select a group");
                        // memberCountLabel.setText(""); // Removed
                        messageContainer.getChildren().clear();
                        sendButton.setDisable(true);
                        fileButton.setDisable(true);
                        manageMembersButton.setDisable(true);
                        leaveGroupButton.setDisable(true);
                        addMemberButton.setDisable(true);
                        updateGroupButton.setDisable(true);
                        deleteGroupButton.setDisable(true);
                        if (typingStatusLabel != null) {
                            typingStatusLabel.setVisible(false);
                        }
                        loadGroups();
                    } else {
                        showStatus("Failed to leave group");
                    }
                });
            } catch (Exception e) {
                LoggerUtil.error("Error leaving group", e);
                Platform.runLater(() -> showStatus("Error leaving group"));
            }
        }).start();
    }
    
    private void refreshMemberCount() {
        if (selectedGroup == null || groupService == null) return;
        
        new Thread(() -> {
            try {
                Group freshGroup = groupService.getGroupById(selectedGroup.getGroupId());
                if (freshGroup != null) {
                    selectedGroup.setMemberCount(freshGroup.getMemberCount());
                    Platform.runLater(() -> {
                        // memberCountLabel.setText(selectedGroup.getMemberCount() + " members"); // Removed
                        for (int i = 0; i < groupListView.getItems().size(); i++) {
                            Group listGroup = groupListView.getItems().get(i);
                            if (listGroup.getGroupId() == selectedGroup.getGroupId()) {
                                listGroup.setMemberCount(selectedGroup.getMemberCount());
                                groupListView.refresh();
                                break;
                            }
                        }
                    });
                }
            } catch (Exception e) {
                LoggerUtil.error("Error refreshing group member count", e);
            }
        }).start();
    }
    
    @FXML
    private void handleBack() {
        try {
            stopAutoRefresh();
            
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/org/example/danbainoso/client/ui/chat.fxml"));
            Parent root = loader.load();
            
            Stage stage = (Stage) createGroupButton.getScene().getWindow();
            stage.setScene(new Scene(root, 900, 600));
            stage.setTitle("DanBaiNoSo Chat");
        } catch (IOException e) {
            LoggerUtil.error("Error opening chat window", e);
        }
    }
    
    private void startAutoRefresh() {
        refreshTimer = new Timer(true);
        refreshTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> {
                    if (selectedGroup == null) {
                        loadGroups();
                    } else {
                        refreshMemberCount();
                        loadGroupMessages();
                        updateGroupInList(selectedGroup);
                    }
                });
            }
        }, 2000, 2000);
    }
    
    private void updateGroupInList(Group group) {
        for (int i = 0; i < groupListView.getItems().size(); i++) {
            Group listGroup = groupListView.getItems().get(i);
            if (listGroup.getGroupId() == group.getGroupId()) {
                listGroup.setMemberCount(group.getMemberCount());
                groupListView.refresh();
                break;
            }
        }
    }
    
    private void stopAutoRefresh() {
        if (refreshTimer != null) {
            refreshTimer.cancel();
        }
    }
    
    private void showStatus(String message) {
        statusLabel.setText(message);
        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> statusLabel.setText("Ready"));
            }
        }, 3000);
    }
    
    private void scrollToBottom() {
        Platform.runLater(() -> {
            messageScrollPane.layout();
            messageScrollPane.setVvalue(1.0d);
        });
    }
}

