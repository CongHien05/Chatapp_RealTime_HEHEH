package org.example.danbainoso.shared;

import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.MessageReaction;
import org.example.danbainoso.shared.models.User;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

public interface ChatService extends Remote {

    /**
     * Register a new user
     * @param user User object with username, email, password
     * @return true if registration successful, false otherwise
     */
    boolean register(User user, String plainPassword) throws RemoteException;

    /**
     * User login
     * @param username Username
     * @param password Plain text password
     * @return User object if login successful, null otherwise
     */
    User login(String username, String password) throws RemoteException;

    /**
     * User logout
     * @param userId User ID
     * @return true if logout successful
     */
    boolean logout(int userId) throws RemoteException;

    /**
     * Send a message
     * @param message Message object
     * @return true if message sent successfully
     */
    boolean sendMessage(Message message) throws RemoteException;

    /**
     * Get messages between two users
     * @param userId1 First user ID
     * @param userId2 Second user ID
     * @param limit Maximum number of messages to retrieve
     * @return List of messages
     */
    List<Message> getMessages(int userId1, int userId2, int limit) throws RemoteException;

    /**
     * Get all messages for a user (both sent and received)
     * @param userId User ID
     * @param limit Maximum number of messages
     * @return List of messages
     */
    List<Message> getAllMessagesForUser(int userId, int limit) throws RemoteException;

    /**
     * Get all online users
     * @return List of online users
     */
    List<User> getOnlineUsers() throws RemoteException;

    /**
     * Get all users
     * @return List of all users
     */
    List<User> getAllUsers() throws RemoteException;

    /**
     * Get user by ID
     * @param userId User ID
     * @return User object or null
     */
    User getUserById(int userId) throws RemoteException;

    /**
     * Get user by username
     * @param username Username
     * @return User object or null
     */
    User getUserByUsername(String username) throws RemoteException;

    /**
     * Update user status
     * @param userId User ID
     * @param status New status
     * @return true if update successful
     */
    boolean updateUserStatus(int userId, User.UserStatus status) throws RemoteException;

    /**
     * Mark message as read
     * @param messageId Message ID
     * @return true if update successful
     */
    boolean markMessageAsRead(int messageId) throws RemoteException;

    /**
     * Get unread message count for user
     * @param userId User ID
     * @return Number of unread messages
     */
    int getUnreadMessageCount(int userId) throws RemoteException;

    // ========================================
    // MESSAGE REACTIONS
    // ========================================

    /**
     * Add a reaction to a message
     * @param reaction MessageReaction object containing messageId, userId, and emoji
     * @return true if reaction added successfully
     */
    boolean addMessageReaction(MessageReaction reaction) throws RemoteException;

    /**
     * Remove a reaction from a message
     * @param messageId Message ID
     * @param userId User ID who is removing the reaction
     * @param emoji Emoji to remove
     * @return true if reaction removed successfully
     */
    boolean removeMessageReaction(int messageId, int userId, String emoji) throws RemoteException;

    /**
     * Get all reactions for a specific message
     * @param messageId Message ID
     * @return List of MessageReaction objects
     */
    List<MessageReaction> getMessageReactions(int messageId) throws RemoteException;

    /**
     * Get user's reaction to a message (if any)
     * @param messageId Message ID
     * @param userId User ID
     * @return MessageReaction object or null if user hasn't reacted
     */
    MessageReaction getUserReactionToMessage(int messageId, int userId) throws RemoteException;
}