package org.example.danbainoso.server;

import com.google.gson.Gson;
import org.apache.commons.io.FileUtils;
import org.example.danbainoso.shared.FileService;
import org.example.danbainoso.shared.models.FileTransfer;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class FileServiceImpl extends UnicastRemoteObject implements FileService {
   //test de up len
    private static final int CHUNK_SIZE = 1024 * 1024; // 1MB chunks
    private static final String UPLOAD_DIR = "uploads/";

    private Connection conn;

    // ⭐ KEY FIX: Store FileTransfer object with all metadata
    private final Map<Integer, FileTransfer> activeUploads = new HashMap<>();
    private final Map<Integer, Map<Integer, byte[]>> uploadBuffers = new HashMap<>();

    private final Gson gson = new Gson();

    public FileServiceImpl() throws RemoteException {
        super();
        try {
            conn = org.example.danbainoso.database.DatabaseConnection.getConnection();

            // Create upload directory
            File uploadDir = new File(UPLOAD_DIR);
            if (!uploadDir.exists()) {
                uploadDir.mkdirs();
                LoggerUtil.info("✓ Created upload directory: {}", uploadDir.getAbsolutePath());
            }

            LoggerUtil.info("✓ FileServiceImpl initialized. Upload dir: {}",
                    uploadDir.getAbsolutePath());
        } catch (SQLException e) {
            LoggerUtil.error("Failed to initialize FileServiceImpl", e);
            throw new RemoteException("Database connection failed", e);
        }
    }

    @Override
    public int uploadFileChunk(FileTransfer fileTransfer, byte[] chunk,
                               int chunkIndex, int totalChunks) throws RemoteException {
        try {
            int fileId;

            // ⭐ First chunk - create file record and store metadata
            if (chunkIndex == 0) {
                LoggerUtil.info("📝 Creating file record for: {}", fileTransfer.getFileName());

                fileId = createFileRecord(fileTransfer);

                if (fileId <= 0) {
                    LoggerUtil.error("❌ Failed to create file record - invalid ID: {}", fileId);
                    return -1; // ⭐ Return -1 to indicate error
                }

                // ⭐ CRITICAL: Update the FileTransfer object with new ID
                fileTransfer.setFileId(fileId);

                // ⭐ Store the FileTransfer object for later use
                activeUploads.put(fileId, fileTransfer);
                uploadBuffers.put(fileId, new HashMap<>());

                LoggerUtil.info("✓ File record created with ID: {}", fileId);
            } else {
                // Get fileId from passed object or stored metadata
                fileId = fileTransfer.getFileId();

                if (fileId <= 0 || !activeUploads.containsKey(fileId)) {
                    LoggerUtil.error("❌ Invalid or missing file ID: {}", fileId);
                    return -1; // ⭐ Return -1 to indicate error
                }
            }

            // Store chunk in buffer
            Map<Integer, byte[]> chunks = uploadBuffers.get(fileId);
            if (chunks == null) {
                LoggerUtil.error("❌ No upload buffer for file {}", fileId);
                return -1;
            }

            chunks.put(chunkIndex, chunk);

            LoggerUtil.info("✓ Received chunk {}/{} for file {} ({} bytes)",
                    chunkIndex + 1, totalChunks, fileId, chunk.length);

            // If all chunks received, write to disk
            if (chunks.size() == totalChunks) {
                LoggerUtil.info("📦 All chunks received, writing file to disk...");
                boolean writeSuccess = writeCompleteFile(fileId, chunks, totalChunks);

                if (!writeSuccess) {
                    LoggerUtil.error("❌ Failed to write file to disk");
                    return -1;
                }

                LoggerUtil.info("✓ File written successfully");
            }

            // ⭐ Return the fileId so client can use it
            return fileId;

        } catch (Exception e) {
            LoggerUtil.error("❌ Error uploading file chunk", e);
            throw new RemoteException("Upload failed", e);
        }
    }

    @Override
    public FileTransfer finalizeUpload(int fileId) throws RemoteException {
        try {
            LoggerUtil.info("🔄 Finalizing upload for file ID: {}", fileId);

            // ⭐ Validate fileId
            if (fileId <= 0) {
                LoggerUtil.error("❌ Invalid file ID: {}", fileId);
                return null;
            }

            // ⭐ Check if file exists in database
            FileTransfer fileTransfer = getFileInfo(fileId);
            if (fileTransfer == null) {
                LoggerUtil.error("❌ File not found in database: {}", fileId);
                return null;
            }

            // Update status to COMPLETED
            String sql = "UPDATE file_transfers SET status = 'COMPLETED' WHERE file_id = ?";
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, fileId);
                int updated = pstmt.executeUpdate();

                if (updated == 0) {
                    LoggerUtil.error("❌ Failed to update file status for ID: {}", fileId);
                    return null;
                }

                LoggerUtil.info("✓ File status updated to COMPLETED");
            }

            // ⭐ Clean up buffers
            uploadBuffers.remove(fileId);
            activeUploads.remove(fileId);

            LoggerUtil.info("✓ Upload buffers cleaned");

            // ⭐ Get updated file info
            fileTransfer = getFileInfo(fileId);

            if (fileTransfer == null || fileTransfer.getStatus() != FileTransfer.FileStatus.COMPLETED) {
                LoggerUtil.error("❌ Failed to verify file completion");
                return null;
            }

            // ⭐ Send WebSocket notification
            sendFileNotification(fileTransfer);

            LoggerUtil.info("✅ Upload finalized successfully: {}", fileTransfer.getFileName());

            return fileTransfer;

        } catch (Exception e) {
            LoggerUtil.error("❌ Error finalizing upload", e);
            throw new RemoteException("Finalize failed", e);
        }
    }

    /**
     * ⭐ Send WebSocket notification when file upload completes
     */
    private void sendFileNotification(FileTransfer fileTransfer) {
        try {
            Map<String, Object> notification = new HashMap<>();
            notification.put("type", "new_file");
            notification.put("fileId", fileTransfer.getFileId());
            notification.put("senderId", fileTransfer.getSenderId());
            notification.put("senderName", fileTransfer.getSenderName());
            notification.put("fileName", fileTransfer.getFileName());
            notification.put("fileSize", fileTransfer.getFileSize());
            notification.put("fileType", fileTransfer.getFileType());
            notification.put("uploadedAt", fileTransfer.getUploadedAt().getTime());

            if (fileTransfer.getReceiverId() != null) {
                // Direct message file - send to receiver
                notification.put("receiverId", fileTransfer.getReceiverId());
                WebSocketServer.sendToUser(fileTransfer.getReceiverId(), notification);
                LoggerUtil.info("✓ File notification sent to user {}: {}",
                        fileTransfer.getReceiverId(), fileTransfer.getFileName());

            } else if (fileTransfer.getGroupId() != null) {
                // Group file - send to all group members
                notification.put("groupId", fileTransfer.getGroupId());
                WebSocketServer.sendToGroup(fileTransfer.getGroupId(), notification);
                LoggerUtil.info("✓ File notification sent to group {}: {}",
                        fileTransfer.getGroupId(), fileTransfer.getFileName());
            }

        } catch (Exception e) {
            LoggerUtil.error("Failed to send file notification", e);
            // Don't throw - notification failure shouldn't break upload
        }
    }

    @Override
    public byte[] downloadFileChunk(int fileId, int chunkIndex) throws RemoteException {
        try {
            FileTransfer file = getFileInfo(fileId);
            if (file == null) {
                LoggerUtil.error("File not found: {}", fileId);
                return null;
            }

            File diskFile = new File(file.getFilePath());
            if (!diskFile.exists()) {
                LoggerUtil.error("File not found on disk: {}", file.getFilePath());
                return null;
            }

            // Read specific chunk
            try (RandomAccessFile raf = new RandomAccessFile(diskFile, "r")) {
                long offset = (long) chunkIndex * CHUNK_SIZE;
                long remaining = diskFile.length() - offset;
                int chunkSize = (int) Math.min(CHUNK_SIZE, remaining);

                byte[] chunk = new byte[chunkSize];
                raf.seek(offset);
                raf.readFully(chunk);

                LoggerUtil.info("Sent chunk {} for file {} ({})", chunkIndex, fileId, file.getFileName());
                return chunk;
            }

        } catch (Exception e) {
            LoggerUtil.error("Error downloading file chunk", e);
            throw new RemoteException("Download failed", e);
        }
    }

    @Override
    public FileTransfer getFileInfo(int fileId) throws RemoteException {
        String sql = "SELECT f.*, u.full_name as sender_name " +
                "FROM file_transfers f " +
                "JOIN users u ON f.sender_id = u.user_id " +
                "WHERE f.file_id = ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, fileId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return extractFileFromResultSet(rs);
            } else {
                LoggerUtil.warn("⚠ File ID {} not found in database", fileId);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting file info", e);
            throw new RemoteException("Failed to get file info", e);
        }
        return null;
    }

    @Override
    public List<FileTransfer> getReceivedFiles(int userId, int limit) throws RemoteException {
        List<FileTransfer> files = new ArrayList<>();
        String sql = "SELECT f.*, u.full_name as sender_name " +
                "FROM file_transfers f " +
                "JOIN users u ON f.sender_id = u.user_id " +
                "WHERE f.receiver_id = ? AND f.status = 'COMPLETED' " +
                "ORDER BY f.uploaded_at DESC LIMIT ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, userId);
            pstmt.setInt(2, limit);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                files.add(extractFileFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting received files", e);
            throw new RemoteException("Failed to get files", e);
        }
        return files;
    }

    @Override
    public List<FileTransfer> getSentFiles(int userId, int limit) throws RemoteException {
        List<FileTransfer> files = new ArrayList<>();
        String sql = "SELECT f.*, u.full_name as sender_name " +
                "FROM file_transfers f " +
                "JOIN users u ON f.sender_id = u.user_id " +
                "WHERE f.sender_id = ? AND f.status = 'COMPLETED' " +
                "ORDER BY f.uploaded_at DESC LIMIT ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, userId);
            pstmt.setInt(2, limit);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                files.add(extractFileFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting sent files", e);
            throw new RemoteException("Failed to get files", e);
        }
        return files;
    }

    @Override
    public List<FileTransfer> getGroupFiles(int groupId, int limit) throws RemoteException {
        List<FileTransfer> files = new ArrayList<>();
        String sql = "SELECT f.*, u.full_name as sender_name " +
                "FROM file_transfers f " +
                "JOIN users u ON f.sender_id = u.user_id " +
                "WHERE f.group_id = ? AND f.status = 'COMPLETED' " +
                "ORDER BY f.uploaded_at DESC LIMIT ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, groupId);
            pstmt.setInt(2, limit);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                files.add(extractFileFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting group files", e);
            throw new RemoteException("Failed to get files", e);
        }
        return files;
    }

    @Override
    public boolean deleteFile(int fileId, int userId) throws RemoteException {
        try {
            FileTransfer file = getFileInfo(fileId);
            if (file == null || file.getSenderId() != userId) {
                return false;
            }

            // Delete from disk
            File diskFile = new File(file.getFilePath());
            if (diskFile.exists()) {
                diskFile.delete();
            }

            // Update status in DB
            String sql = "UPDATE file_transfers SET status = 'DELETED' WHERE file_id = ?";
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, fileId);
                return pstmt.executeUpdate() > 0;
            }

        } catch (Exception e) {
            LoggerUtil.error("Error deleting file", e);
            throw new RemoteException("Delete failed", e);
        }
    }

    @Override
    public int getChunkCount(long fileSize) throws RemoteException {
        return (int) Math.ceil((double) fileSize / CHUNK_SIZE);
    }

    /**
     * ⭐ Create file record in database and return generated ID
     */
    private int createFileRecord(FileTransfer file) throws SQLException {
        String sql = "INSERT INTO file_transfers (sender_id, receiver_id, group_id, " +
                "file_name, file_type, file_size, file_path, status) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')";

        // Generate unique file path
        String filePath = UPLOAD_DIR + System.currentTimeMillis() + "_" + file.getFileName();

        try (PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            pstmt.setInt(1, file.getSenderId());

            if (file.getReceiverId() != null) {
                pstmt.setInt(2, file.getReceiverId());
            } else {
                pstmt.setNull(2, Types.INTEGER);
            }

            if (file.getGroupId() != null) {
                pstmt.setInt(3, file.getGroupId());
            } else {
                pstmt.setNull(3, Types.INTEGER);
            }

            pstmt.setString(4, file.getFileName());
            pstmt.setString(5, file.getFileType());
            pstmt.setLong(6, file.getFileSize());
            pstmt.setString(7, filePath);

            int rowsAffected = pstmt.executeUpdate();

            if (rowsAffected == 0) {
                LoggerUtil.error("❌ No rows inserted into database");
                throw new SQLException("Failed to create file record - no rows affected");
            }

            // ⭐ Get generated ID
            try (ResultSet rs = pstmt.getGeneratedKeys()) {
                if (rs.next()) {
                    int fileId = rs.getInt(1);

                    // ⭐ Update the FileTransfer object
                    file.setFileId(fileId);
                    file.setFilePath(filePath);

                    LoggerUtil.info("✓ File record created - ID: {}, Path: {}", fileId, filePath);
                    return fileId;
                } else {
                    LoggerUtil.error("❌ Failed to get generated file ID");
                    throw new SQLException("Failed to get generated file ID");
                }
            }
        }
    }

    /**
     * ⭐ Write complete file to disk after all chunks received
     */
    private boolean writeCompleteFile(int fileId, Map<Integer, byte[]> chunks, int totalChunks) {
        try {
            FileTransfer file = activeUploads.get(fileId);
            if (file == null) {
                LoggerUtil.error("❌ No file metadata found for ID: {}", fileId);
                return false;
            }

            File diskFile = new File(file.getFilePath());

            // Create parent directories if needed
            File parentDir = diskFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                parentDir.mkdirs();
            }

            try (FileOutputStream fos = new FileOutputStream(diskFile)) {
                for (int i = 0; i < totalChunks; i++) {
                    byte[] chunk = chunks.get(i);
                    if (chunk == null) {
                        LoggerUtil.error("❌ Missing chunk {} for file {}", i, fileId);
                        return false;
                    }
                    fos.write(chunk);
                }
            }

            LoggerUtil.info("✓ File {} written to disk: {} ({} bytes)",
                    file.getFileName(), diskFile.getAbsolutePath(), diskFile.length());
            return true;

        } catch (Exception e) {
            LoggerUtil.error("❌ Error writing file to disk", e);
            return false;
        }
    }

    /**
     * ⭐ Extract FileTransfer object from ResultSet
     */
    private FileTransfer extractFileFromResultSet(ResultSet rs) throws SQLException {
        FileTransfer file = new FileTransfer();
        file.setFileId(rs.getInt("file_id"));
        file.setSenderId(rs.getInt("sender_id"));

        int receiverId = rs.getInt("receiver_id");
        if (!rs.wasNull()) {
            file.setReceiverId(receiverId);
        }

        int groupId = rs.getInt("group_id");
        if (!rs.wasNull()) {
            file.setGroupId(groupId);
        }

        file.setFileName(rs.getString("file_name"));
        file.setFileType(rs.getString("file_type"));
        file.setFileSize(rs.getLong("file_size"));
        file.setFilePath(rs.getString("file_path"));

        String statusStr = rs.getString("status");
        file.setStatus(FileTransfer.FileStatus.valueOf(statusStr.toUpperCase()));

        file.setUploadedAt(rs.getTimestamp("uploaded_at"));

        try {
            file.setSenderName(rs.getString("sender_name"));
        } catch (SQLException ignored) {
            // sender_name might not always be available
        }

        return file;
    }


    @Override
    public List<FileTransfer> getFilesBetweenUsers(int userId1, int userId2, int limit) throws RemoteException {
        List<FileTransfer> files = new ArrayList<>();
        String sql = "SELECT f.*, u.full_name as sender_name " +
                "FROM file_transfers f " +
                "JOIN users u ON f.sender_id = u.user_id " +
                "WHERE ((f.sender_id = ? AND f.receiver_id = ?) OR " +
                "       (f.sender_id = ? AND f.receiver_id = ?)) " +
                "AND f.status = 'COMPLETED' " +
                "ORDER BY f.uploaded_at ASC LIMIT ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, userId1);
            pstmt.setInt(2, userId2);
            pstmt.setInt(3, userId2);
            pstmt.setInt(4, userId1);
            pstmt.setInt(5, limit);

            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                files.add(extractFileFromResultSet(rs));
            }

            LoggerUtil.info("✓ Loaded {} files between users {} and {}",
                    files.size(), userId1, userId2);

        } catch (SQLException e) {
            LoggerUtil.error("Error getting files between users", e);
            throw new RemoteException("Failed to get files", e);
        }
        return files;
    }







}