package org.example.danbainoso.database;

import org.example.danbainoso.shared.models.MessageReaction;
import org.example.danbainoso.utils.LoggerUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO for Message Reactions
 */
public class MessageReactionDAO {

    /**
     * Add a reaction to a message
     * If user already reacted with the same emoji, do nothing (UNIQUE constraint)
     * If user already reacted with different emoji, update it
     */
    public boolean addReaction(MessageReaction reaction) {
        try {
            // First check if user already has a reaction on this message
            MessageReaction existing = getUserReaction(reaction.getMessageId(), reaction.getUserId());

            if (existing != null) {
                // Update existing reaction
                String sql = "UPDATE message_reactions SET emoji = ?, created_at = NOW() " +
                        "WHERE message_id = ? AND user_id = ?";

                try (Connection conn = DatabaseConnection.getConnection();
                     PreparedStatement stmt = conn.prepareStatement(sql)) {

                    stmt.setString(1, reaction.getEmoji());
                    stmt.setInt(2, reaction.getMessageId());
                    stmt.setInt(3, reaction.getUserId());

                    int rows = stmt.executeUpdate();

                    if (rows > 0) {
                        LoggerUtil.info("Updated reaction for message {} by user {}: {}",
                                reaction.getMessageId(), reaction.getUserId(), reaction.getEmoji());
                    }

                    return rows > 0;
                }
            } else {
                // Insert new reaction
                String sql = "INSERT INTO message_reactions (message_id, user_id, emoji, created_at) " +
                        "VALUES (?, ?, ?, NOW())";

                try (Connection conn = DatabaseConnection.getConnection();
                     PreparedStatement stmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

                    stmt.setInt(1, reaction.getMessageId());
                    stmt.setInt(2, reaction.getUserId());
                    stmt.setString(3, reaction.getEmoji());

                    int rows = stmt.executeUpdate();

                    if (rows > 0) {
                        try (ResultSet generatedKeys = stmt.getGeneratedKeys()) {
                            if (generatedKeys.next()) {
                                reaction.setReactionId(generatedKeys.getInt(1));
                            }
                        }

                        LoggerUtil.info("Added reaction to message {} by user {}: {}",
                                reaction.getMessageId(), reaction.getUserId(), reaction.getEmoji());
                    }

                    return rows > 0;
                }
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error adding message reaction", e);
            return false;
        }
    }

    /**
     * Remove a reaction from a message
     */
    public boolean removeReaction(int messageId, int userId, String emoji) {
        try {
            String sql = "DELETE FROM message_reactions " +
                    "WHERE message_id = ? AND user_id = ? AND emoji = ?";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, messageId);
                stmt.setInt(2, userId);
                stmt.setString(3, emoji);

                int rows = stmt.executeUpdate();

                if (rows > 0) {
                    LoggerUtil.info("Removed reaction from message {} by user {}: {}",
                            messageId, userId, emoji);
                }

                return rows > 0;
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error removing message reaction", e);
            return false;
        }
    }

    /**
     * Get all reactions for a specific message
     */
    public List<MessageReaction> getReactionsByMessage(int messageId) {
        List<MessageReaction> reactions = new ArrayList<>();

        try {
            String sql = "SELECT r.reaction_id, r.message_id, r.user_id, r.emoji, r.created_at, " +
                    "u.username, u.full_name " +
                    "FROM message_reactions r " +
                    "JOIN users u ON r.user_id = u.user_id " +
                    "WHERE r.message_id = ? " +
                    "ORDER BY r.created_at ASC";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, messageId);

                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        MessageReaction reaction = new MessageReaction();
                        reaction.setReactionId(rs.getInt("reaction_id"));
                        reaction.setMessageId(rs.getInt("message_id"));
                        reaction.setUserId(rs.getInt("user_id"));
                        reaction.setEmoji(rs.getString("emoji"));
                        reaction.setCreatedAt(rs.getTimestamp("created_at"));
                        reaction.setUsername(rs.getString("username"));

                        reactions.add(reaction);
                    }
                }
            }

            LoggerUtil.debug("Retrieved {} reactions for message {}", reactions.size(), messageId);

        } catch (SQLException e) {
            LoggerUtil.error("Error getting message reactions", e);
        }

        return reactions;
    }

    /**
     * Get a specific user's reaction to a message
     */
    public MessageReaction getUserReaction(int messageId, int userId) {
        try {
            String sql = "SELECT r.reaction_id, r.message_id, r.user_id, r.emoji, r.created_at, " +
                    "u.username, u.full_name " +
                    "FROM message_reactions r " +
                    "JOIN users u ON r.user_id = u.user_id " +
                    "WHERE r.message_id = ? AND r.user_id = ?";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, messageId);
                stmt.setInt(2, userId);

                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        MessageReaction reaction = new MessageReaction();
                        reaction.setReactionId(rs.getInt("reaction_id"));
                        reaction.setMessageId(rs.getInt("message_id"));
                        reaction.setUserId(rs.getInt("user_id"));
                        reaction.setEmoji(rs.getString("emoji"));
                        reaction.setCreatedAt(rs.getTimestamp("created_at"));
                        reaction.setUsername(rs.getString("username"));

                        return reaction;
                    }
                }
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting user reaction", e);
        }

        return null;
    }

    /**
     * Remove all reactions from a user
     */
    public boolean removeAllUserReactions(int userId) {
        try {
            String sql = "DELETE FROM message_reactions WHERE user_id = ?";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, userId);

                int rows = stmt.executeUpdate();
                LoggerUtil.info("Removed {} reactions from user {}", rows, userId);

                return true;
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error removing user reactions", e);
            return false;
        }
    }

    /**
     * Get reaction count for a message
     */
    public int getReactionCount(int messageId) {
        try {
            String sql = "SELECT COUNT(*) as count FROM message_reactions WHERE message_id = ?";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, messageId);

                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt("count");
                    }
                }
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting reaction count", e);
        }

        return 0;
    }

    /**
     * Get reaction count by emoji for a message
     */
    public java.util.Map<String, Integer> getReactionCountByEmoji(int messageId) {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();

        try {
            String sql = "SELECT emoji, COUNT(*) as count " +
                    "FROM message_reactions " +
                    "WHERE message_id = ? " +
                    "GROUP BY emoji";

            try (Connection conn = DatabaseConnection.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {

                stmt.setInt(1, messageId);

                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        counts.put(rs.getString("emoji"), rs.getInt("count"));
                    }
                }
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting reaction counts by emoji", e);
        }

        return counts;
    }
}