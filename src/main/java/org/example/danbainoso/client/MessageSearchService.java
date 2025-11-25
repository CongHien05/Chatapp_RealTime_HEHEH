package org.example.danbainoso.client;

import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service for searching messages
 */
public class MessageSearchService {

    private ClientRMI clientRMI;
    private List<Message> cachedMessages;

    public MessageSearchService() {
        this.clientRMI = ClientRMI.getInstance();
        this.cachedMessages = new ArrayList<>();
    }

    /**
     * Search messages by keyword
     */
    public List<Message> searchMessages(String keyword, int userId, int limit) {
        try {
            // Get all messages for user
            List<Message> allMessages = clientRMI.getAllMessagesForUser(userId, limit);

            if (keyword == null || keyword.trim().isEmpty()) {
                return allMessages;
            }

            String searchTerm = keyword.toLowerCase().trim();

            // Filter by content
            return allMessages.stream()
                    .filter(msg -> msg.getContent().toLowerCase().contains(searchTerm))
                    .collect(Collectors.toList());

        } catch (Exception e) {
            LoggerUtil.error("Error searching messages", e);
            return new ArrayList<>();
        }
    }

    /**
     * Search messages with a specific user
     */
    public List<Message> searchInConversation(String keyword, int userId, int otherUserId, int limit) {
        try {
            List<Message> messages = clientRMI.getMessages(otherUserId, limit);

            if (keyword == null || keyword.trim().isEmpty()) {
                return messages;
            }

            String searchTerm = keyword.toLowerCase().trim();

            return messages.stream()
                    .filter(msg -> msg.getContent().toLowerCase().contains(searchTerm))
                    .collect(Collectors.toList());

        } catch (Exception e) {
            LoggerUtil.error("Error searching conversation", e);
            return new ArrayList<>();
        }
    }

    /**
     * Search messages by date range
     */
    public List<Message> searchByDateRange(
            int userId,
            java.sql.Timestamp start,
            java.sql.Timestamp end,
            int limit) {

        try {
            List<Message> allMessages = clientRMI.getAllMessagesForUser(userId, limit);

            return allMessages.stream()
                    .filter(msg -> {
                        java.sql.Timestamp msgTime = msg.getCreatedAt();
                        return msgTime != null &&
                                msgTime.after(start) &&
                                msgTime.before(end);
                    })
                    .collect(Collectors.toList());

        } catch (Exception e) {
            LoggerUtil.error("Error searching by date", e);
            return new ArrayList<>();
        }
    }

    /**
     * Search messages from specific sender
     */
    public List<Message> searchBySender(String senderName, int userId, int limit) {
        try {
            List<Message> allMessages = clientRMI.getAllMessagesForUser(userId, limit);

            String searchName = senderName.toLowerCase().trim();

            return allMessages.stream()
                    .filter(msg -> {
                        String name = msg.getSenderName();
                        return name != null && name.toLowerCase().contains(searchName);
                    })
                    .collect(Collectors.toList());

        } catch (Exception e) {
            LoggerUtil.error("Error searching by sender", e);
            return new ArrayList<>();
        }
    }

    /**
     * Get message statistics
     */
    public MessageStats getMessageStats(int userId) {
        try {
            List<Message> messages = clientRMI.getAllMessagesForUser(userId, 10000);

            MessageStats stats = new MessageStats();
            stats.totalMessages = messages.size();
            stats.sentMessages = (int) messages.stream()
                    .filter(msg -> msg.getSenderId() == userId)
                    .count();
            stats.receivedMessages = stats.totalMessages - stats.sentMessages;

            return stats;

        } catch (Exception e) {
            LoggerUtil.error("Error getting message stats", e);
            return new MessageStats();
        }
    }

    /**
     * Message statistics
     */
    public static class MessageStats {
        public int totalMessages;
        public int sentMessages;
        public int receivedMessages;

        @Override
        public String toString() {
            return String.format("Total: %d, Sent: %d, Received: %d",
                    totalMessages, sentMessages, receivedMessages);
        }
    }
}