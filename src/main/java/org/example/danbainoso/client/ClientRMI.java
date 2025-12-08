package org.example.danbainoso.client;

import org.example.danbainoso.shared.ChatService;
import org.example.danbainoso.shared.FileService;
import org.example.danbainoso.shared.FriendService;
import org.example.danbainoso.shared.models.FileTransfer;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.MessageReaction;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.ArrayList;
import java.util.List;

public class ClientRMI {

    private static ClientRMI instance;
    private ChatService chatService;
    private FriendService friendService;
    private User currentUser;

    // Server IP từ config
    private static final String SERVER_IP = Config.getClientServerHost();

    private ClientRMI() {}

    public static ClientRMI getInstance() {
        if (instance == null) {
            instance = new ClientRMI();
        }
        return instance;
    }

    /**
     * Connect to RMI server
     */
    public boolean connect() {
        try {
            int port = Config.getRmiPort();

            LoggerUtil.info("Connecting to RMI server at {}:{}", SERVER_IP, port);

            Registry registry = LocateRegistry.getRegistry(SERVER_IP, port);
            chatService = (ChatService) registry.lookup("ChatService");

            LoggerUtil.info("Successfully connected to RMI server");
            return true;

        } catch (RemoteException e) {
            LoggerUtil.error("Failed to connect to RMI server (RemoteException)", e);
            chatService = null;
            return false;

        } catch (NotBoundException e) {
            LoggerUtil.error("ChatService not available on server", e);
            chatService = null;
            return false;
        }
    }


    private boolean ensureConnected() {
        if (chatService != null) return true;

        LoggerUtil.warn("Lost connection to RMI server → reconnecting...");
        return connect();
    }

    public boolean isConnected() {
        return chatService != null;
    }

    // ------------------------------
    // USER AUTH
    // ------------------------------

    public boolean register(User user, String password) {
        try {
            if (!ensureConnected()) return false;
            return chatService.register(user, password);

        } catch (RemoteException e) {
            LoggerUtil.error("Error during registration", e);
            chatService = null;
            return false;
        }
    }

    public List<FileTransfer> getFilesBetweenUsers(int otherUserId, int limit) {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            FileService fileService = (FileService) registry.lookup("FileService");

            return fileService.getFilesBetweenUsers(
                    currentUser.getUserId(),
                    otherUserId,
                    limit
            );
        } catch (Exception e) {
            LoggerUtil.error("Error getting files between users", e);
            return new ArrayList<>();
        }
    }

    public boolean downloadFile(int fileId, File saveLocation, DownloadProgressCallback callback) {
        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            FileService fileService = (FileService) registry.lookup("FileService");

            // Get file info
            FileTransfer fileInfo = fileService.getFileInfo(fileId);
            if (fileInfo == null) {
                LoggerUtil.error("❌ File not found: {}", fileId);
                return false;
            }

            long fileSize = fileInfo.getFileSize();
            int totalChunks = fileService.getChunkCount(fileSize);

            LoggerUtil.info("📥 Downloading file: {} ({} chunks)", fileInfo.getFileName(), totalChunks);

            // Download and write chunks
            try (FileOutputStream fos = new FileOutputStream(saveLocation)) {
                for (int i = 0; i < totalChunks; i++) {
                    byte[] chunk = fileService.downloadFileChunk(fileId, i);

                    if (chunk == null || chunk.length == 0) {
                        LoggerUtil.error("❌ Failed to download chunk {}", i);
                        return false;
                    }

                    fos.write(chunk);

                    // Update progress
                    if (callback != null) {
                        double progress = (double) (i + 1) / totalChunks;
                        callback.onProgress(i + 1, totalChunks, progress);
                    }

                    LoggerUtil.info("✓ Downloaded chunk {}/{}", i + 1, totalChunks);
                }
            }

            LoggerUtil.info("✅ Download complete: {}", saveLocation.getAbsolutePath());
            return true;

        } catch (Exception e) {
            LoggerUtil.error("❌ Error downloading file", e);
            return false;
        }
    }

    public interface DownloadProgressCallback {
        void onProgress(int currentChunk, int totalChunks, double progress);
    }


    public User login(String username, String password) {
        try {
            if (!ensureConnected()) return null;

            User user = chatService.login(username, password);
            if (user != null) {
                this.currentUser = user;
                LoggerUtil.info("User logged in: {}", username);
            }
            return user;

        } catch (RemoteException e) {
            LoggerUtil.error("Error during login", e);
            chatService = null;
            return null;
        }
    }

    public boolean logout() {
        try {
            if (currentUser != null && chatService != null) {
                boolean ok = chatService.logout(currentUser.getUserId());
                if (ok) {
                    LoggerUtil.info("User logged out");
                    currentUser = null;
                }
                return ok;
            }
            return false;

        } catch (RemoteException e) {
            LoggerUtil.error("Error during logout", e);
            chatService = null;
            return false;
        }
    }

    // ------------------------------
    // MESSAGING
    // ------------------------------

    public boolean sendMessage(int receiverId, String content) {
        try {
            if (currentUser == null) {
                LoggerUtil.warn("Cannot send message: user not logged in");
                return false;
            }

            if (!ensureConnected()) return false;

            Message message = new Message(currentUser.getUserId(), receiverId, content);
            return chatService.sendMessage(message);

        } catch (RemoteException e) {
            LoggerUtil.error("Error sending message", e);
            chatService = null;
            return false;
        }
    }

    public List<Message> getMessages(int otherUserId, int limit) {
        try {
            if (!ensureConnected()) return List.of();
            if (currentUser == null) return List.of();

            return chatService.getMessages(currentUser.getUserId(), otherUserId, limit);

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting messages", e);
            chatService = null;
            return List.of();
        }
    }

    public List<Message> getAllMessagesForUser(int userId, int limit) {
        try {
            if (!ensureConnected()) return List.of();
            return chatService.getAllMessagesForUser(userId, limit);

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting all messages for user", e);
            chatService = null;
            return List.of();
        }
    }

    // ------------------------------
    // MESSAGE REACTIONS
    // ------------------------------

    /**
     * Add a reaction to a message
     */
    public boolean addMessageReaction(int messageId, String emoji) {
        try {
            if (currentUser == null) {
                LoggerUtil.warn("Cannot add reaction: user not logged in");
                return false;
            }

            if (!ensureConnected()) return false;

            MessageReaction reaction = new MessageReaction(messageId, currentUser.getUserId(), emoji);
            boolean success = chatService.addMessageReaction(reaction);

            if (success) {
                LoggerUtil.info("Added reaction {} to message {}", emoji, messageId);
            }

            return success;

        } catch (RemoteException e) {
            LoggerUtil.error("Error adding message reaction", e);
            chatService = null;
            return false;
        } catch (Exception e) {
            LoggerUtil.error("Unexpected error adding reaction", e);
            return false;
        }
    }

    /**
     * Remove a reaction from a message
     */
    public boolean removeMessageReaction(int messageId, String emoji) {
        try {
            if (currentUser == null) {
                LoggerUtil.warn("Cannot remove reaction: user not logged in");
                return false;
            }

            if (!ensureConnected()) return false;

            boolean success = chatService.removeMessageReaction(messageId, currentUser.getUserId(), emoji);

            if (success) {
                LoggerUtil.info("Removed reaction {} from message {}", emoji, messageId);
            }

            return success;

        } catch (RemoteException e) {
            LoggerUtil.error("Error removing message reaction", e);
            chatService = null;
            return false;
        } catch (Exception e) {
            LoggerUtil.error("Unexpected error removing reaction", e);
            return false;
        }
    }

    /**
     * Get all reactions for a message
     */
    public List<MessageReaction> getMessageReactions(int messageId) {
        try {
            if (!ensureConnected()) return List.of();

            return chatService.getMessageReactions(messageId);

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting message reactions", e);
            chatService = null;
            return List.of();
        } catch (Exception e) {
            LoggerUtil.error("Unexpected error getting reactions", e);
            return List.of();
        }
    }

    // ------------------------------
    // VOICE MESSAGES
    // ------------------------------

    /**
     * Send a voice message
     */
    public boolean sendVoiceMessage(int receiverId, byte[] audioData) {
        try {
            if (currentUser == null) {
                LoggerUtil.warn("Cannot send voice message: user not logged in");
                return false;
            }

            if (!ensureConnected()) return false;

            // For now, we'll encode audio data as base64 and send as text message
            // In production, you should use proper file transfer
            String audioBase64 = java.util.Base64.getEncoder().encodeToString(audioData);
            Message message = new Message(currentUser.getUserId(), receiverId, "[Voice Message]");
            // Note: Using TEXT type since VOICE is not in enum. In production, add VOICE to MessageType enum
            message.setMessageType(Message.MessageType.TEXT);
            // TODO: Store audio data separately or in message metadata

            boolean success = chatService.sendMessage(message);

            if (success) {
                LoggerUtil.info("Sent voice message to user {}", receiverId);
            }

            return success;

        } catch (RemoteException e) {
            LoggerUtil.error("Error sending voice message", e);
            chatService = null;
            return false;
        } catch (Exception e) {
            LoggerUtil.error("Unexpected error sending voice message", e);
            return false;
        }
    }

    // ------------------------------
    // USERS
    // ------------------------------

    public List<User> getOnlineUsers() {
        try {
            if (!ensureConnected()) return List.of();
            return chatService.getOnlineUsers();

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting online users", e);
            chatService = null;
            return List.of();
        }
    }

    public List<User> getAllUsers() {
        try {
            if (!ensureConnected()) return List.of();
            return chatService.getAllUsers();

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting all users", e);
            chatService = null;
            return List.of();
        }
    }

    public User getUserByUsername(String username) {
        try {
            if (!ensureConnected()) return null;
            return chatService.getUserByUsername(username);

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting user by username", e);
            chatService = null;
            return null;
        }
    }

    public User getUserById(int userId) {
        try {
            if (!ensureConnected()) return null;
            return chatService.getUserById(userId);

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting user by ID", e);
            chatService = null;
            return null;
        }
    }

    public int getUnreadMessageCount() {
        try {
            if (!ensureConnected()) return 0;
            if (currentUser == null) return 0;

            return chatService.getUnreadMessageCount(currentUser.getUserId());

        } catch (RemoteException e) {
            LoggerUtil.error("Error getting unread count", e);
            chatService = null;
            return 0;
        }
    }

    public boolean markMessageAsRead(int messageId) {
        try {
            if (!ensureConnected()) return false;
            return chatService.markMessageAsRead(messageId);

        } catch (RemoteException e) {
            LoggerUtil.error("Error marking message as read", e);
            chatService = null;
            return false;
        }
    }

    // ------------------------------
    // CURRENT USER
    // ------------------------------

    public User getCurrentUser() {
        return currentUser;
    }

    public boolean isLoggedIn() {
        return currentUser != null;
    }

    // ------------------------------
    // FRIEND SERVICE
    // ------------------------------

    private FriendService getFriendService() {
        try {
            if (friendService == null) {
                Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
                friendService = (FriendService) registry.lookup("FriendService");
            }
            return friendService;
        } catch (Exception e) {
            LoggerUtil.error("Error getting FriendService", e);
            return null;
        }
    }

    public boolean sendFriendRequestByEmail(String email) {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return false;
            return service.sendFriendRequestByEmail(currentUser.getUserId(), email);
        } catch (RemoteException e) {
            LoggerUtil.error("Error sending friend request", e);
            return false;
        }
    }

    public boolean acceptFriendRequest(int friendId) {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return false;
            return service.acceptFriendRequest(currentUser.getUserId(), friendId);
        } catch (RemoteException e) {
            LoggerUtil.error("Error accepting friend request", e);
            return false;
        }
    }

    public boolean rejectFriendRequest(int friendId) {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return false;
            return service.rejectFriendRequest(currentUser.getUserId(), friendId);
        } catch (RemoteException e) {
            LoggerUtil.error("Error rejecting friend request", e);
            return false;
        }
    }

    public boolean removeFriend(int friendId) {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return false;
            return service.removeFriend(currentUser.getUserId(), friendId);
        } catch (RemoteException e) {
            LoggerUtil.error("Error removing friend", e);
            return false;
        }
    }

    public List<User> getFriends() {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return new ArrayList<>();
            return service.getFriends(currentUser.getUserId());
        } catch (RemoteException e) {
            LoggerUtil.error("Error getting friends", e);
            return new ArrayList<>();
        }
    }

    public List<User> getPendingRequests() {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return new ArrayList<>();
            return service.getPendingRequests(currentUser.getUserId());
        } catch (RemoteException e) {
            LoggerUtil.error("Error getting pending requests", e);
            return new ArrayList<>();
        }
    }

    public boolean isFriend(int userId1, int userId2) {
        try {
            FriendService service = getFriendService();
            if (service == null) return false;
            return service.isFriend(userId1, userId2);
        } catch (RemoteException e) {
            LoggerUtil.error("Error checking friendship", e);
            return false;
        }
    }

    public boolean blockUser(int blockedId) {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return false;
            return service.blockUser(currentUser.getUserId(), blockedId);
        } catch (RemoteException e) {
            LoggerUtil.error("Error blocking user", e);
            return false;
        }
    }

    public boolean unblockUser(int blockedId) {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return false;
            return service.unblockUser(currentUser.getUserId(), blockedId);
        } catch (RemoteException e) {
            LoggerUtil.error("Error unblocking user", e);
            return false;
        }
    }

    public boolean isBlocked(int blockerId, int blockedId) {
        try {
            FriendService service = getFriendService();
            if (service == null) return false;
            return service.isBlocked(blockerId, blockedId);
        } catch (RemoteException e) {
            LoggerUtil.error("Error checking block status", e);
            return false;
        }
    }

    public boolean isEitherBlocked(int userId1, int userId2) {
        try {
            FriendService service = getFriendService();
            if (service == null) return false;
            return service.isEitherBlocked(userId1, userId2);
        } catch (RemoteException e) {
            LoggerUtil.error("Error checking if either blocked", e);
            return false;
        }
    }

    public List<User> getBlockedUsers() {
        try {
            FriendService service = getFriendService();
            if (service == null || currentUser == null) return new ArrayList<>();
            return service.getBlockedUsers(currentUser.getUserId());
        } catch (RemoteException e) {
            LoggerUtil.error("Error getting blocked users", e);
            return new ArrayList<>();
        }
    }

}