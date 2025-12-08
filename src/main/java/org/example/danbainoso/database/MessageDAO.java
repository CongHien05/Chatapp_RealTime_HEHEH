package org.example.danbainoso.database;

import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.utils.LoggerUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class MessageDAO {

    /**
     * Save a new message
     */
    public boolean saveMessage(Message message) {
        String sql = "INSERT INTO messages (sender_id, receiver_id, group_id, content, message_type) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            pstmt.setInt(1, message.getSenderId());

            if (message.getReceiverId() != null) {
                pstmt.setInt(2, message.getReceiverId());
            } else {
                pstmt.setNull(2, Types.INTEGER);
            }

            if (message.getGroupId() != null) {
                pstmt.setInt(3, message.getGroupId());
            } else {
                pstmt.setNull(3, Types.INTEGER);
            }

            pstmt.setString(4, message.getContent());
            pstmt.setString(5, message.getMessageType().name().toLowerCase());

            int affectedRows = pstmt.executeUpdate();

            if (affectedRows > 0) {
                try (ResultSet rs = pstmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        message.setMessageId(rs.getInt(1));
                    }
                }
                LoggerUtil.info("Message saved: {}", message.getMessageId());
                return true;
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error saving message", e);
        }
        return false;
    }

    /**
     * Get messages between two users
     */
    public List<Message> getMessagesBetweenUsers(int userId1, int userId2, int limit) {
        List<Message> messages = new ArrayList<>();
        String sql = "SELECT m.*, " +
                "u1.username as sender_name, " +
                "u2.username as receiver_name " +
                "FROM messages m " +
                "JOIN users u1 ON m.sender_id = u1.user_id " +
                "LEFT JOIN users u2 ON m.receiver_id = u2.user_id " +
                "WHERE (m.sender_id = ? AND m.receiver_id = ?) " +
                "   OR (m.sender_id = ? AND m.receiver_id = ?) " +
                "ORDER BY m.created_at DESC " +
                "LIMIT ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId1);
            pstmt.setInt(2, userId2);
            pstmt.setInt(3, userId2);
            pstmt.setInt(4, userId1);
            pstmt.setInt(5, limit);

            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                messages.add(extractMessageFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting messages between users", e);
        }
        return messages;
    }

    /**
     * Get all messages for a user (sent and received)
     */
    public List<Message> getAllMessagesForUser(int userId, int limit) {
        List<Message> messages = new ArrayList<>();
        String sql = "SELECT m.*, " +
                "u1.username as sender_name, " +
                "u2.username as receiver_name " +
                "FROM messages m " +
                "JOIN users u1 ON m.sender_id = u1.user_id " +
                "LEFT JOIN users u2 ON m.receiver_id = u2.user_id " +
                "WHERE m.sender_id = ? OR m.receiver_id = ? " +
                "ORDER BY m.created_at DESC " +
                "LIMIT ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId);
            pstmt.setInt(2, userId);
            pstmt.setInt(3, limit);

            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                messages.add(extractMessageFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting all messages for user", e);
        }
        return messages;
    }

    /**
     * Get messages by group ID
     */
    public List<Message> getMessagesByGroupId(int groupId, int limit) {
        List<Message> messages = new ArrayList<>();

        String sql = "SELECT m.*, " +
                "COALESCE(u.full_name, u.username) as sender_name " +
                "FROM messages m " +
                "JOIN users u ON m.sender_id = u.user_id " +
                "WHERE m.group_id = ? " +
                "ORDER BY m.created_at DESC " +
                "LIMIT ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            pstmt.setInt(2, limit);

            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                messages.add(extractMessageFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting group messages", e);
        }

        return messages;
    }

    /**
     * Get a single message by ID
     * @param messageId Message ID
     * @return Message object or null if not found
     */
    public Message getMessageById(int messageId) {
        try {
            String sql = "SELECT m.message_id, m.sender_id, m.receiver_id, m.group_id, " +
                    "m.content, m.message_type, m.is_read, m.created_at, " +
                    "s.username as sender_username, s.full_name as sender_name, " +
                    "r.username as receiver_username, r.full_name as receiver_name " +
                    "FROM messages m " +
                    "JOIN users s ON m.sender_id = s.user_id " +
                    "LEFT JOIN users r ON m.receiver_id = r.user_id " +
                    "WHERE m.message_id = ?";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, messageId);

                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        Message message = new Message();
                        message.setMessageId(rs.getInt("message_id"));
                        message.setSenderId(rs.getInt("sender_id"));

                        int receiverId = rs.getInt("receiver_id");
                        if (!rs.wasNull()) {
                            message.setReceiverId(receiverId);
                        }

                        int groupId = rs.getInt("group_id");
                        if (!rs.wasNull()) {
                            message.setGroupId(groupId);
                        }

                        message.setContent(rs.getString("content"));

                        // FIXED: Parse message_type string to enum
                        String typeStr = rs.getString("message_type");
                        message.setMessageType(Message.MessageType.valueOf(typeStr.toUpperCase()));

                        message.setRead(rs.getBoolean("is_read"));
                        message.setCreatedAt(rs.getTimestamp("created_at"));

                        // Set sender and receiver names if available
                        try {
                            message.setSenderName(rs.getString("sender_name"));
                        } catch (SQLException ignored) {}

                        try {
                            message.setReceiverName(rs.getString("receiver_name"));
                        } catch (SQLException ignored) {}

                        return message;
                    }
                }
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting message by ID", e);
        }

        return null;
    }

    /**
     * Mark message as read
     */
    public boolean markAsRead(int messageId) {
        String sql = "UPDATE messages SET is_read = TRUE WHERE message_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, messageId);
            return pstmt.executeUpdate() > 0;

        } catch (SQLException e) {
            LoggerUtil.error("Error marking message as read", e);
        }
        return false;
    }

    /**
     * Get unread message count for a user
     */
    public int getUnreadCount(int userId) {
        String sql = "SELECT COUNT(*) FROM messages WHERE receiver_id = ? AND is_read = FALSE";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return rs.getInt(1);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting unread count", e);
        }
        return 0;
    }

    /**
     * Delete a message
     */
    public boolean deleteMessage(int messageId) {
        String sql = "DELETE FROM messages WHERE message_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, messageId);
            return pstmt.executeUpdate() > 0;

        } catch (SQLException e) {
            LoggerUtil.error("Error deleting message", e);
        }
        return false;
    }

    /**
     * Extract Message object from ResultSet
     */
    private Message extractMessageFromResultSet(ResultSet rs) throws SQLException {
        Message message = new Message();
        message.setMessageId(rs.getInt("message_id"));
        message.setSenderId(rs.getInt("sender_id"));

        int receiverId = rs.getInt("receiver_id");
        if (!rs.wasNull()) {
            message.setReceiverId(receiverId);
        }

        int groupId = rs.getInt("group_id");
        if (!rs.wasNull()) {
            message.setGroupId(groupId);
        }

        message.setContent(rs.getString("content"));

        String typeStr = rs.getString("message_type");
        try {
            message.setMessageType(Message.MessageType.valueOf(typeStr.toUpperCase()));
        } catch (IllegalArgumentException e) {
            // Fallback to TEXT if message_type is not recognized (e.g., old database without 'system')
            LoggerUtil.warn("Unknown message_type: {}, defaulting to TEXT", typeStr);
            message.setMessageType(Message.MessageType.TEXT);
        }

        message.setRead(rs.getBoolean("is_read"));
        message.setCreatedAt(rs.getTimestamp("created_at"));

        // Set transient fields if available
        try {
            String senderName = rs.getString("sender_name");
            message.setSenderName(senderName);
        } catch (SQLException ignored) {}

        try {
            message.setReceiverName(rs.getString("receiver_name"));
        } catch (SQLException ignored) {}

        return message;
    }
}