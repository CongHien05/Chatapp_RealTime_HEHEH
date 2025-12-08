package org.example.danbainoso.server;

import org.example.danbainoso.database.BlockDAO;
import org.example.danbainoso.database.MessageDAO;
import org.example.danbainoso.database.MessageReactionDAO;
import org.example.danbainoso.database.UserDAO;
import org.example.danbainoso.shared.ChatService;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.MessageReaction;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChatServiceImpl extends UnicastRemoteObject implements ChatService {

    private final UserDAO userDAO;
    private final MessageDAO messageDAO;
    private final MessageReactionDAO reactionDAO;
    private WebSocketServer wsServer;

    public ChatServiceImpl() throws RemoteException {
        super();
        this.userDAO = new UserDAO();
        this.messageDAO = new MessageDAO();
        this.reactionDAO = new MessageReactionDAO();
        LoggerUtil.info("ChatServiceImpl initialized");
    }

    public void setWebSocketServer(WebSocketServer wsServer) {
        this.wsServer = wsServer;
    }

    @Override
    public boolean register(User user, String plainPassword) throws RemoteException {
        try {
            // Validate input
            if (user.getUsername() == null || user.getUsername().trim().isEmpty()) {
                LoggerUtil.warn("Registration failed: username is empty");
                return false;
            }

            if (user.getEmail() == null || user.getEmail().trim().isEmpty()) {
                LoggerUtil.warn("Registration failed: email is empty");
                return false;
            }

            if (plainPassword == null || plainPassword.trim().isEmpty()) {
                LoggerUtil.warn("Registration failed: password is empty");
                return false;
            }

            // Check if username already exists
            if (userDAO.usernameExists(user.getUsername())) {
                LoggerUtil.warn("Registration failed: username {} already exists", user.getUsername());
                return false;
            }

            // Check if email already exists
            if (userDAO.emailExists(user.getEmail())) {
                LoggerUtil.warn("Registration failed: email {} already exists", user.getEmail());
                return false;
            }

            // Create user
            boolean success = userDAO.createUser(user, plainPassword);
            if (success) {
                LoggerUtil.info("User registered successfully: {}", user.getUsername());
            }
            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error during registration", e);
            throw new RemoteException("Registration failed", e);
        }
    }

    @Override
    public User login(String username, String password) throws RemoteException {
        try {
            LoggerUtil.info("Login attempt for user: {}", username);

            User user = userDAO.findByUsernameAndPassword(username, password);

            if (user != null) {
                // Update status to online
                userDAO.updateStatus(user.getUserId(), User.UserStatus.ONLINE);
                userDAO.updateLastLogin(user.getUserId());
                user.setStatus(User.UserStatus.ONLINE);

                LoggerUtil.info("User logged in successfully: {}", username);
            } else {
                LoggerUtil.warn("Login failed for user: {}", username);
            }

            return user;

        } catch (Exception e) {
            LoggerUtil.error("Error during login", e);
            throw new RemoteException("Login failed", e);
        }
    }

    @Override
    public boolean logout(int userId) throws RemoteException {
        try {
            boolean success = userDAO.updateStatus(userId, User.UserStatus.OFFLINE);
            if (success) {
                LoggerUtil.info("User {} logged out", userId);
            }
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error during logout", e);
            throw new RemoteException("Logout failed", e);
        }
    }

    @Override
    public boolean sendMessage(Message message) throws RemoteException {
        try {
            // Check if either user has blocked the other
            if (message.getReceiverId() != null) {
                BlockDAO blockDAO = new BlockDAO();
                if (blockDAO.isEitherBlocked(message.getSenderId(), message.getReceiverId())) {
                    LoggerUtil.warn("Message blocked: users {} and {} have blocked each other",
                            message.getSenderId(), message.getReceiverId());
                    return false;
                }
            }
            
            boolean success = messageDAO.saveMessage(message);
            if (success) {
                LoggerUtil.info("Message sent from user {} to user {}",
                        message.getSenderId(), message.getReceiverId());

                // Push notification via WebSocket
                if (wsServer != null && message.getReceiverId() != null) {
                    User sender = userDAO.findById(message.getSenderId());
                    String senderName = sender != null ? sender.getFullName() : "Unknown";
                    String preview = message.getContent();
                    if (preview.length() > 50) {
                        preview = preview.substring(0, 50) + "...";
                    }

                    wsServer.pushNewMessage(
                            message.getReceiverId(),
                            message.getSenderId(),
                            senderName,
                            preview
                    );
                }
            }
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error sending message", e);
            throw new RemoteException("Failed to send message", e);
        }
    }

    @Override
    public List<Message> getMessages(int userId1, int userId2, int limit) throws RemoteException {
        try {
            // Get messages
            List<Message> messages = messageDAO.getMessagesBetweenUsers(userId1, userId2, limit);

            // Load reactions for each message
            for (Message message : messages) {
                List<MessageReaction> reactions = reactionDAO.getReactionsByMessage(message.getMessageId());
                message.setReactions(reactions);
            }

            return messages;
        } catch (Exception e) {
            LoggerUtil.error("Error getting messages", e);
            throw new RemoteException("Failed to get messages", e);
        }
    }

    @Override
    public List<Message> getAllMessagesForUser(int userId, int limit) throws RemoteException {
        try {
            // Get messages
            List<Message> messages = messageDAO.getAllMessagesForUser(userId, limit);

            // Load reactions for each message
            for (Message message : messages) {
                List<MessageReaction> reactions = reactionDAO.getReactionsByMessage(message.getMessageId());
                message.setReactions(reactions);
            }

            return messages;
        } catch (Exception e) {
            LoggerUtil.error("Error getting all messages for user", e);
            throw new RemoteException("Failed to get messages", e);
        }
    }

    @Override
    public List<User> getOnlineUsers() throws RemoteException {
        try {
            return userDAO.findOnlineUsers();
        } catch (Exception e) {
            LoggerUtil.error("Error getting online users", e);
            throw new RemoteException("Failed to get online users", e);
        }
    }

    @Override
    public List<User> getAllUsers() throws RemoteException {
        try {
            return userDAO.findAll();
        } catch (Exception e) {
            LoggerUtil.error("Error getting all users", e);
            throw new RemoteException("Failed to get users", e);
        }
    }

    @Override
    public User getUserById(int userId) throws RemoteException {
        try {
            return userDAO.findById(userId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting user by ID", e);
            throw new RemoteException("Failed to get user", e);
        }
    }

    @Override
    public User getUserByUsername(String username) throws RemoteException {
        try {
            return userDAO.findByUsername(username);
        } catch (Exception e) {
            LoggerUtil.error("Error getting user by username", e);
            throw new RemoteException("Failed to get user", e);
        }
    }

    @Override
    public boolean updateUserStatus(int userId, User.UserStatus status) throws RemoteException {
        try {
            return userDAO.updateStatus(userId, status);
        } catch (Exception e) {
            LoggerUtil.error("Error updating user status", e);
            throw new RemoteException("Failed to update status", e);
        }
    }

    @Override
    public boolean markMessageAsRead(int messageId) throws RemoteException {
        try {
            return messageDAO.markAsRead(messageId);
        } catch (Exception e) {
            LoggerUtil.error("Error marking message as read", e);
            throw new RemoteException("Failed to mark message as read", e);
        }
    }

    @Override
    public int getUnreadMessageCount(int userId) throws RemoteException {
        try {
            return messageDAO.getUnreadCount(userId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting unread message count", e);
            throw new RemoteException("Failed to get unread count", e);
        }
    }

    // ========================================
    // MESSAGE REACTIONS
    // ========================================

    @Override
    public boolean addMessageReaction(MessageReaction reaction) throws RemoteException {
        try {
            LoggerUtil.info("Adding reaction: messageId={}, userId={}, emoji={}",
                    reaction.getMessageId(), reaction.getUserId(), reaction.getEmoji());

            boolean success = reactionDAO.addReaction(reaction);

            if (success) {
                LoggerUtil.info("✓ Reaction added successfully");

                // ⭐ Send WebSocket notification to both users in the conversation
                Message message = messageDAO.getMessageById(reaction.getMessageId());
                if (message != null) {
                    // FIXED: Sử dụng wsServer thay vì webSocketServer
                    // Notify message sender
                    if (wsServer != null && wsServer.isUserConnected(message.getSenderId())) {
                        wsServer.pushReactionUpdate(message.getSenderId(), reaction.getMessageId());
                        LoggerUtil.debug("Notified sender {} about reaction", message.getSenderId());
                    }

                    // Notify message receiver
                    if (message.getReceiverId() != null) {
                        if (wsServer != null && wsServer.isUserConnected(message.getReceiverId())) {
                            wsServer.pushReactionUpdate(message.getReceiverId(), reaction.getMessageId());
                            LoggerUtil.debug("Notified receiver {} about reaction", message.getReceiverId());
                        }
                    }
                }
            } else {
                LoggerUtil.warn("Failed to add reaction to database");
            }

            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error adding message reaction", e);
            throw new RemoteException("Failed to add reaction", e);
        }
    }

    @Override
    public boolean removeMessageReaction(int messageId, int userId, String emoji) throws RemoteException {
        try {
            LoggerUtil.info("Removing reaction: messageId={}, userId={}, emoji={}",
                    messageId, userId, emoji);

            boolean success = reactionDAO.removeReaction(messageId, userId, emoji);

            if (success) {
                LoggerUtil.info("✓ Reaction removed successfully");

                // ⭐ Send WebSocket notification
                Message message = messageDAO.getMessageById(messageId);
                if (message != null) {
                    // FIXED: Sử dụng wsServer thay vì webSocketServer
                    // Notify message sender
                    if (wsServer != null && wsServer.isUserConnected(message.getSenderId())) {
                        wsServer.pushReactionUpdate(message.getSenderId(), messageId);
                    }

                    // Notify message receiver
                    if (message.getReceiverId() != null) {
                        if (wsServer != null && wsServer.isUserConnected(message.getReceiverId())) {
                            wsServer.pushReactionUpdate(message.getReceiverId(), messageId);
                        }
                    }
                }
            }

            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error removing message reaction", e);
            throw new RemoteException("Failed to remove reaction", e);
        }
    }

    @Override
    public List<MessageReaction> getMessageReactions(int messageId) throws RemoteException {
        try {
            LoggerUtil.debug("Fetching reactions for message {}", messageId);

            List<MessageReaction> reactions = reactionDAO.getReactionsByMessage(messageId);

            LoggerUtil.debug("Found {} reactions for message {}", reactions.size(), messageId);

            return reactions;

        } catch (Exception e) {
            LoggerUtil.error("Error getting message reactions", e);
            throw new RemoteException("Failed to get reactions", e);
        }
    }

    @Override
    public MessageReaction getUserReactionToMessage(int messageId, int userId) throws RemoteException {
        try {
            LoggerUtil.debug("Fetching user {} reaction to message {}", userId, messageId);

            MessageReaction reaction = reactionDAO.getUserReaction(messageId, userId);

            if (reaction != null) {
                LoggerUtil.debug("User {} has reacted with {} to message {}",
                        userId, reaction.getEmoji(), messageId);
            } else {
                LoggerUtil.debug("User {} has not reacted to message {}", userId, messageId);
            }

            return reaction;

        } catch (Exception e) {
            LoggerUtil.error("Error getting user reaction", e);
            throw new RemoteException("Failed to get user reaction", e);
        }
    }

    /**
     * Notify users about reaction update via WebSocket
     */
    private void notifyReactionUpdate(int messageId) {
        if (wsServer == null) return;

        try {
            // Get message to find sender and receiver
            Message message = messageDAO.getMessageById(messageId);
            if (message == null) return;

            Map<String, Object> notification = new HashMap<>();
            notification.put("type", "reaction");
            notification.put("messageId", messageId);

            // Send notification to both sender and receiver
            sendNotificationToUser(message.getSenderId(), notification);
            if (message.getReceiverId() != null) {
                sendNotificationToUser(message.getReceiverId(), notification);
            }

            LoggerUtil.debug("Sent reaction update notification for message {}", messageId);

        } catch (Exception e) {
            LoggerUtil.error("Error notifying reaction update", e);
        }
    }

    /**
     * Send notification to a specific user via WebSocket
     */
    private void sendNotificationToUser(int userId, Map<String, Object> notification) {
        if (wsServer != null && wsServer.isUserConnected(userId)) {
            try {
                String json = new com.google.gson.Gson().toJson(notification);
                // Note: You'll need to add a method in WebSocketServer to send to specific user
                // For now, this is a placeholder
                LoggerUtil.debug("Would send notification to user {}: {}", userId, json);
            } catch (Exception e) {
                LoggerUtil.error("Error sending notification to user {}", userId, e);
            }
        }
    }
}