package org.example.danbainoso.shared.models;

import java.io.Serializable;
import java.sql.Timestamp;

/**
 * Message reactions (emoji reactions like Facebook/Slack)
 */
public class MessageReaction implements Serializable {
    private static final long serialVersionUID = 1L;

    private int reactionId;
    private int messageId;
    private int userId;
    private String emoji;
    private Timestamp createdAt;

    // Transient
    private transient String username;

    // Common reactions
    public static final String LIKE = "👍";
    public static final String LOVE = "❤️";
    public static final String LAUGH = "😂";
    public static final String WOW = "😮";
    public static final String SAD = "😢";
    public static final String ANGRY = "😠";
    public static final String FIRE = "🔥";
    public static final String PARTY = "🎉";

    public MessageReaction() {
        this.createdAt = new Timestamp(System.currentTimeMillis());
    }

    public MessageReaction(int messageId, int userId, String emoji) {
        this();
        this.messageId = messageId;
        this.userId = userId;
        this.emoji = emoji;
    }

    // Getters and Setters
    public int getReactionId() {
        return reactionId;
    }

    public void setReactionId(int reactionId) {
        this.reactionId = reactionId;
    }

    public int getMessageId() {
        return messageId;
    }

    public void setMessageId(int messageId) {
        this.messageId = messageId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getEmoji() {
        return emoji;
    }

    public void setEmoji(String emoji) {
        this.emoji = emoji;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    @Override
    public String toString() {
        return "MessageReaction{" +
                "messageId=" + messageId +
                ", userId=" + userId +
                ", emoji='" + emoji + '\'' +
                '}';
    }
}