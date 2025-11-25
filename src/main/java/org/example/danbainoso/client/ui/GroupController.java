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
import javafx.stage.Stage;
import org.example.danbainoso.client.ClientRMI;
import org.example.danbainoso.shared.models.Group;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.Timer;
import java.util.TimerTask;
import java.util.stream.Collectors;

public class GroupController {

    @FXML private Label groupCountLabel;
    @FXML private Label groupNameLabel;
    @FXML private Label memberCountLabel;
    @FXML private Label statusLabel;

    @FXML private ListView<Group> groupListView;
    @FXML private TextField searchField;

    @FXML private VBox messageContainer;
    @FXML private ScrollPane messageScrollPane;
    @FXML private TextArea messageInput;

    @FXML private Button sendButton;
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
    private org.example.danbainoso.shared.UserService userService; // Thêm UserService
    private Timer refreshTimer;
    private String currentUserRole; // Lưu vai trò của user trong nhóm



    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm");

    @FXML
    public void initialize() {

        clientRMI = ClientRMI.getInstance();
        currentUser = clientRMI.getCurrentUser();

        if (currentUser == null) {
            LoggerUtil.error("No user logged in!");
            return;
        }

        // Connect to GroupService
        connectToServices();

        // Setup group list
        setupGroupList();

        // Load groups
        loadGroups();

        // Setup search
        searchField.textProperty().addListener((obs, old, newVal) -> filterGroups(newVal));

        // Setup message input
        messageInput.setOnKeyPressed(event -> {
            if (event.getCode().toString().equals("ENTER") && !event.isShiftDown()) {
                event.consume();
                handleSendMessage();
            }
        });

        // Start auto-refresh
        startAutoRefresh();
    }


    private void connectToServices() {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getHostConfig(), 1099);

            groupService = (org.example.danbainoso.shared.GroupService) registry.lookup("GroupService");
            LoggerUtil.info("Connected to GroupService");

            // Kết nối tới UserService
            userService = (org.example.danbainoso.shared.UserService) registry.lookup("UserService");
            LoggerUtil.info("Connected to UserService");

        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to RMI services", e);
            showStatus("Failed to connect to services");
        }
    }

    private void selectGroup(Group group) {
        selectedGroup = group;
        groupNameLabel.setText(group.getGroupName());
        memberCountLabel.setText(group.getMemberCount() + " members");

        sendButton.setDisable(false);
        manageMembersButton.setDisable(false);
        leaveGroupButton.setDisable(false);

        // Kiểm tra vai trò của user và cập nhật UI
        checkUserRoleAndSetPermissions();

        loadGroupMessages();
    }
    private void checkUserRoleAndSetPermissions() {
        if (selectedGroup == null) return;

        new Thread(() -> {
            try {
                String role = groupService.getMemberRole(selectedGroup.getGroupId(), currentUser.getUserId());
                Platform.runLater(() -> {
                    currentUserRole = role;
                    boolean isAdmin = "admin".equals(currentUserRole);

                    // Hiển thị/ẩn các nút admin
                    addMemberButton.setVisible(isAdmin);
                    addMemberButton.setManaged(isAdmin);
                    addMemberButton.setDisable(!isAdmin);

                    updateGroupButton.setVisible(isAdmin);
                    updateGroupButton.setManaged(isAdmin);
                    updateGroupButton.setDisable(!isAdmin);

                    deleteGroupButton.setVisible(isAdmin);
                    deleteGroupButton.setManaged(isAdmin);
                    deleteGroupButton.setDisable(!isAdmin);
                });
            } catch (Exception e) {
                LoggerUtil.error("Error checking user role", e);
                Platform.runLater(() -> showStatus("Error checking permissions"));
            }
        }).start();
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

                    Label infoLabel = new Label(group.getMemberCount() + " members");
                    infoLabel.setStyle("-fx-text-fill: #666; -fx-font-size: 11;");

                    container.getChildren().addAll(nameLabel, infoLabel);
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
        new Thread(() -> {
            try {
                List<Group> groups = groupService.getUserGroups(currentUser.getUserId());

                Platform.runLater(() -> {
                    groupListView.getItems().clear();
                    groupListView.getItems().addAll(groups);
                    groupCountLabel.setText(groups.size() + " groups");
                    showStatus("Loaded " + groups.size() + " groups");
                });

            } catch (Exception e) {
                LoggerUtil.error("Error loading groups", e);
                Platform.runLater(() -> showStatus("Failed to load groups"));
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
                    groupListView.getItems().clear();
                    groupListView.getItems().addAll(filtered);
                });

            } catch (Exception e) {
                LoggerUtil.error("Error filtering groups", e);
            }
        }).start();
    }

    @FXML
    private void handleAddMember() {
        if (selectedGroup == null || !"admin".equals(currentUserRole)) {
            showStatus("You do not have permission");
            return;
        }

        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Add Member");
        dialog.setHeaderText("Add a new member to '" + selectedGroup.getGroupName() + "'");
        dialog.setContentText("Enter username:");

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(username -> {
            if (!username.trim().isEmpty()) {
                findAndAddUser(username.trim());
            }
        });
    }

    private void findAndAddUser(String username) {
        new Thread(() -> {
            try {
                // 1. Tìm user bằng username
                User userToAdd = userService.getUserByUsername(username);

                if (userToAdd == null) {
                    Platform.runLater(() -> showStatus("User '" + username + "' not found"));
                    return;
                }

                // 2. Kiểm tra xem user đã ở trong nhóm chưa
                boolean isAlreadyMember = groupService.isMember(selectedGroup.getGroupId(), userToAdd.getUserId());
                if (isAlreadyMember) {
                    Platform.runLater(() -> showStatus("User '" + username + "' is already in the group"));
                    return;
                }

                // 3. Thêm user vào nhóm
                boolean success = groupService.addMember(selectedGroup.getGroupId(), userToAdd.getUserId(), "member");

                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Added '" + username + "' to the group");
                        // Cập nhật lại số lượng thành viên
                        selectedGroup.setMemberCount(selectedGroup.getMemberCount() + 1);
                        memberCountLabel.setText(selectedGroup.getMemberCount() + " members");
                        loadGroups(); // Tải lại danh sách nhóm để cập nhật số lượng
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

    @FXML
    private void handleUpdateGroupName() {
        if (selectedGroup == null || !"admin".equals(currentUserRole)) {
            showStatus("You do not have permission");
            return;
        }

        TextInputDialog dialog = new TextInputDialog(selectedGroup.getGroupName());
        dialog.setTitle("Update Group Name");
        dialog.setHeaderText("Change the name for '" + selectedGroup.getGroupName() + "'");
        dialog.setContentText("New group name:");

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(newName -> {
            if (!newName.trim().isEmpty() && !newName.equals(selectedGroup.getGroupName())) {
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
                        showStatus("Group name updated");
                        selectedGroup.setGroupName(newName);
                        groupNameLabel.setText(newName);
                        loadGroups(); // Tải lại danh sách nhóm để cập nhật tên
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
        if (selectedGroup == null || !"admin".equals(currentUserRole)) {
            showStatus("You do not have permission");
            return;
        }

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Delete Group");
        alert.setHeaderText("DELETE " + selectedGroup.getGroupName() + "?");
        alert.setContentText("This action is permanent and cannot be undone. All messages will be lost. Are you sure?");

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
                        loadGroups();
                        messageContainer.getChildren().clear();
                        groupNameLabel.setText("Select a group");
                        memberCountLabel.setText("");
                        setAllButtonsDisable(true);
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

    private void setAllButtonsDisable(boolean disable) {
        sendButton.setDisable(disable);
        manageMembersButton.setDisable(disable);
        leaveGroupButton.setDisable(disable);

        addMemberButton.setDisable(disable);
        updateGroupButton.setDisable(disable);
        deleteGroupButton.setDisable(disable);

        if (disable) {
            addMemberButton.setVisible(false);
            updateGroupButton.setVisible(false);
            deleteGroupButton.setVisible(false);
        }
    }

    private void loadGroupMessages() {
        if (selectedGroup == null) return;

        System.out.println(">>> LOADING GROUP MESSAGES - Group ID: " + selectedGroup.getGroupId());

        new Thread(() -> {
            try {
                List<Message> messages = groupService.getGroupMessages(selectedGroup.getGroupId(), 50);

                System.out.println(">>> RECEIVED " + messages.size() + " MESSAGES FROM SERVER");

                // Debug first message
                if (!messages.isEmpty()) {
                    Message first = messages.get(0);
                    System.out.println(">>> FIRST MESSAGE - ID: " + first.getMessageId() +
                            ", Sender: " + first.getSenderId() +
                            ", SenderName: '" + first.getSenderName() + "'");
                }

                Platform.runLater(() -> {
                    messageContainer.getChildren().clear();

                    for (int i = messages.size() - 1; i >= 0; i--) {
                        Message msg = messages.get(i);
                        addMessageToUI(msg);
                    }

                    scrollToBottom();
                });

            } catch (Exception e) {
                LoggerUtil.error("Error loading group messages", e);
                e.printStackTrace();
            }
        }).start();
    }

    private void addMessageToUI(Message message) {
        boolean isSentByMe = message.getSenderId() == currentUser.getUserId();

        // DEBUG: In ra thông tin message
        System.out.println("=== DEBUG MESSAGE ===");
        System.out.println("SenderId: " + message.getSenderId());
        System.out.println("SenderName: " + message.getSenderName());
        System.out.println("Content: " + message.getContent());
        System.out.println("IsSentByMe: " + isSentByMe);
        System.out.println("====================");

        HBox messageBox = new HBox();
        messageBox.setPadding(new Insets(5));
        messageBox.setAlignment(isSentByMe ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);

        VBox bubble = new VBox(5);
        bubble.setPadding(new Insets(10));
        bubble.setMaxWidth(400);
        bubble.setStyle(isSentByMe ?
                "-fx-background-color: #4CAF50; -fx-background-radius: 15;" :
                "-fx-background-color: #e0e0e0; -fx-background-radius: 15;");

        // Sender name - LUÔN LUÔN hiển thị trong group chat
        String senderName = message.getSenderName();

        // DEBUG: Kiểm tra sender name
        System.out.println("Checking sender name: '" + senderName + "'");

        if (senderName != null && !senderName.trim().isEmpty()) {
            System.out.println(">>> ADDING SENDER LABEL: " + senderName);

            Label senderLabel = new Label(senderName);
            senderLabel.setStyle((isSentByMe ?
                    "-fx-text-fill: #E8F5E9;" :
                    "-fx-text-fill: #1976D2;") + " -fx-font-weight: bold; -fx-font-size: 11;");
            bubble.getChildren().add(senderLabel);
        } else {
            System.out.println(">>> SENDER NAME IS NULL OR EMPTY!");
        }

        // Message content
        Label contentLabel = new Label(message.getContent());
        contentLabel.setWrapText(true);
        contentLabel.setStyle(isSentByMe ? "-fx-text-fill: white;" : "-fx-text-fill: black;");
        contentLabel.setFont(Font.font("System", 13));

        // Time label
        String timeStr = message.getCreatedAt() != null ?
                message.getCreatedAt().toLocalDateTime().format(TIME_FORMATTER) : "Now";
        Label timeLabel = new Label(timeStr);
        timeLabel.setStyle(isSentByMe ? "-fx-text-fill: #E8F5E9;" : "-fx-text-fill: #666;");
        timeLabel.setFont(Font.font("System", 10));

        bubble.getChildren().addAll(contentLabel, timeLabel);
        messageBox.getChildren().add(bubble);

        messageContainer.getChildren().add(messageBox);
    }


    @FXML
    private void handleSendMessage() {
        if (selectedGroup == null) return;

        String content = messageInput.getText().trim();
        if (content.isEmpty()) return;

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
                        message.setCreatedAt(new java.sql.Timestamp(System.currentTimeMillis()));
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
        if (selectedGroup == null) return;

        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Group Members");
        alert.setHeaderText(selectedGroup.getGroupName());

        new Thread(() -> {
            try {
                List<User> members = groupService.getGroupMembers(selectedGroup.getGroupId());

                StringBuilder sb = new StringBuilder("Members:\n\n");
                for (User member : members) {
                    sb.append("• ").append(member.getFullName())
                            .append(" (@").append(member.getUsername()).append(")\n");
                }

                Platform.runLater(() -> {
                    alert.setContentText(sb.toString());
                    alert.showAndWait();
                });

            } catch (Exception e) {
                LoggerUtil.error("Error loading members", e);
            }
        }).start();
    }

    @FXML
    private void handleLeaveGroup() {
        if (selectedGroup == null) return;

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Leave Group");
        alert.setHeaderText("Leave " + selectedGroup.getGroupName() + "?");
        alert.setContentText("Are you sure you want to leave this group?");

        alert.showAndWait().ifPresent(response -> {
            if (response == ButtonType.OK) {
                leaveGroup();
            }
        });
    }

    private void leaveGroup() {
        new Thread(() -> {
            try {
                boolean success = groupService.removeMember(
                        selectedGroup.getGroupId(),
                        currentUser.getUserId()
                );

                Platform.runLater(() -> {
                    if (success) {
                        showStatus("Left group");
                        selectedGroup = null;
                        loadGroups();
                        messageContainer.getChildren().clear();
                        sendButton.setDisable(true);
                        manageMembersButton.setDisable(true);
                        leaveGroupButton.setDisable(true);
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

    @FXML
    private void handleRefresh() {
        loadGroups();
        if (selectedGroup != null) {
            loadGroupMessages();
        }
        showStatus("Refreshed");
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
                if (selectedGroup != null) {
                    Platform.runLater(() -> loadGroupMessages());
                }
            }
        }, 3000, 3000);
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
        messageScrollPane.setVvalue(1.0);
    }
}