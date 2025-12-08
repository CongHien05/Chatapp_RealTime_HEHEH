package org.example.danbainoso.shared.models;

import java.io.Serializable;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class Message implements Serializable {
    private static final long serialVersionUID = 1L;

    private int messageId;
    private int senderId;
    private Integer receiverId;  // Nullable for group messages
    private Integer groupId;     // Nullable for direct messages
    private String content;
    private MessageType messageType;
    private boolean isRead;
    private Timestamp createdAt;

    // IMPORTANT: Removed 'transient' to allow RMI serialization
    // These fields are not stored in DB but needed for UI display
    private String senderName;
    private String receiverName;

    // NEW: Reactions list - not stored in DB, loaded separately
    private List<MessageReaction> reactions;

    public enum MessageType {
        TEXT, IMAGE, FILE, VIDEO_CALL, SYSTEM
    }

    // Constructors
    public Message() {
        this.messageType = MessageType.TEXT;
        this.isRead = false;
        this.createdAt = new Timestamp(System.currentTimeMillis());
        this.reactions = new ArrayList<>();
    }

    public Message(int senderId, int receiverId, String content) {
        this();
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.content = content;
    }

    public Message(int senderId, int receiverId, String content, MessageType messageType) {
        this(senderId, receiverId, content);
        this.messageType = messageType;
    }

    // Getters and Setters
    public int getMessageId() {
        return messageId;
    }

    public void setMessageId(int messageId) {
        this.messageId = messageId;
    }

    public int getSenderId() {
        return senderId;
    }

    public void setSenderId(int senderId) {
        this.senderId = senderId;
    }

    public Integer getReceiverId() {
        return receiverId;
    }

    public void setReceiverId(Integer receiverId) {
        this.receiverId = receiverId;
    }

    public Integer getGroupId() {
        return groupId;
    }

    public void setGroupId(Integer groupId) {
        this.groupId = groupId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public MessageType getMessageType() {
        return messageType;
    }

    public void setMessageType(MessageType messageType) {
        this.messageType = messageType;
    }

    public boolean isRead() {
        return isRead;
    }

    public void setRead(boolean read) {
        isRead = read;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public String getSenderName() {
        return senderName;
    }

    public void setSenderName(String senderName) {
        this.senderName = senderName;
    }

    public String getReceiverName() {
        return receiverName;
    }

    public void setReceiverName(String receiverName) {
        this.receiverName = receiverName;
    }

    // NEW: Reactions getters and setters
    public List<MessageReaction> getReactions() {
        if (reactions == null) {
            reactions = new ArrayList<>();
        }
        return reactions;
    }

    public void setReactions(List<MessageReaction> reactions) {
        this.reactions = reactions;
    }

    public void addReaction(MessageReaction reaction) {
        if (reactions == null) {
            reactions = new ArrayList<>();
        }
        reactions.add(reaction);
    }

    public void clearReactions() {
        if (reactions != null) {
            reactions.clear();
        }
    }

    public int getReactionCount() {
        return reactions != null ? reactions.size() : 0;
    }

    public boolean hasReactions() {
        return reactions != null && !reactions.isEmpty();
    }

    // Utility methods
    public boolean isGroupMessage() {
        return groupId != null;
    }

    public boolean isDirectMessage() {
        return receiverId != null;
    }

    @Override
    public String toString() {
        return "Message{" +
                "messageId=" + messageId +
                ", senderId=" + senderId +
                ", receiverId=" + receiverId +
                ", groupId=" + groupId +
                ", content='" + content + '\'' +
                ", messageType=" + messageType +
                ", isRead=" + isRead +
                ", senderName='" + senderName + '\'' +
                ", receiverName='" + receiverName + '\'' +
                ", createdAt=" + createdAt +
                ", reactions=" + (reactions != null ? reactions.size() : 0) +
                '}';
    }
}