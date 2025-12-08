package org.example.danbainoso.shared.models;

import java.io.Serializable;
import java.sql.Timestamp;

/**
 * Voice message (audio recording)
 */
public class VoiceMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    private int voiceId;
    private int messageId;
    private String filePath;
    private int duration; // in seconds
    private long fileSize; // in bytes
    private Timestamp createdAt;

    // Transient
    private transient byte[] audioData;

    public VoiceMessage() {
        this.createdAt = new Timestamp(System.currentTimeMillis());
    }

    public VoiceMessage(int messageId, String filePath, int duration, long fileSize) {
        this();
        this.messageId = messageId;
        this.filePath = filePath;
        this.duration = duration;
        this.fileSize = fileSize;
    }

    // Getters and Setters
    public int getVoiceId() {
        return voiceId;
    }

    public void setVoiceId(int voiceId) {
        this.voiceId = voiceId;
    }

    public int getMessageId() {
        return messageId;
    }

    public void setMessageId(int messageId) {
        this.messageId = messageId;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public int getDuration() {
        return duration;
    }

    public void setDuration(int duration) {
        this.duration = duration;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public byte[] getAudioData() {
        return audioData;
    }

    public void setAudioData(byte[] audioData) {
        this.audioData = audioData;
    }

    public String getFormattedDuration() {
        int minutes = duration / 60;
        int seconds = duration % 60;
        return String.format("%d:%02d", minutes, seconds);
    }

    @Override
    public String toString() {
        return "VoiceMessage{" +
                "voiceId=" + voiceId +
                ", messageId=" + messageId +
                ", duration=" + duration +
                "s}";
    }
}