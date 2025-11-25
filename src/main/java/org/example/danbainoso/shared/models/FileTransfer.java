package org.example.danbainoso.shared.models;

import java.io.Serializable;
import java.sql.Timestamp;

public class FileTransfer implements Serializable {
    private static final long serialVersionUID = 1L;

    private int fileId;
    private int senderId;
    private Integer receiverId;
    private Integer groupId;
    private String fileName;
    private String fileType;
    private long fileSize; // in bytes
    private String filePath; // server storage path
    private FileStatus status;
    private Timestamp uploadedAt;

    // Transient fields
    private transient String senderName;
    private transient byte[] fileData; // for transfer

    public enum FileStatus {
        PENDING,    // Upload in progress
        COMPLETED,  // Upload complete
        FAILED,     // Upload failed
        DELETED     // File deleted
    }

    // Constructors
    public FileTransfer() {
        this.status = FileStatus.PENDING;
        this.uploadedAt = new Timestamp(System.currentTimeMillis());
    }

    public FileTransfer(int senderId, String fileName, String fileType, long fileSize) {
        this();
        this.senderId = senderId;
        this.fileName = fileName;
        this.fileType = fileType;
        this.fileSize = fileSize;
    }

    // Getters and Setters
    public int getFileId() {
        return fileId;
    }

    public void setFileId(int fileId) {
        this.fileId = fileId;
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

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getFileType() {
        return fileType;
    }

    public void setFileType(String fileType) {
        this.fileType = fileType;
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public FileStatus getStatus() {
        return status;
    }

    public void setStatus(FileStatus status) {
        this.status = status;
    }

    public Timestamp getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Timestamp uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public String getSenderName() {
        return senderName;
    }

    public void setSenderName(String senderName) {
        this.senderName = senderName;
    }

    public byte[] getFileData() {
        return fileData;
    }

    public void setFileData(byte[] fileData) {
        this.fileData = fileData;
    }

    // Utility methods
    public String getFormattedSize() {
        if (fileSize < 1024) {
            return fileSize + " B";
        } else if (fileSize < 1024 * 1024) {
            return String.format("%.2f KB", fileSize / 1024.0);
        } else if (fileSize < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", fileSize / (1024.0 * 1024.0));
        } else {
            return String.format("%.2f GB", fileSize / (1024.0 * 1024.0 * 1024.0));
        }
    }

    public boolean isImage() {
        if (fileType == null) return false;
        return fileType.startsWith("image/");
    }

    public boolean isVideo() {
        if (fileType == null) return false;
        return fileType.startsWith("video/");
    }

    public boolean isDocument() {
        if (fileType == null) return false;
        return fileType.contains("pdf") ||
                fileType.contains("doc") ||
                fileType.contains("xls") ||
                fileType.contains("ppt") ||
                fileType.contains("text");
    }

    public String getFileIcon() {
        if (isImage()) return "🖼️";
        if (isVideo()) return "🎥";
        if (isDocument()) return "📄";
        return "📎";
    }

    @Override
    public String toString() {
        return "FileTransfer{" +
                "fileId=" + fileId +
                ", fileName='" + fileName + '\'' +
                ", fileSize=" + getFormattedSize() +
                ", status=" + status +
                '}';
    }
}