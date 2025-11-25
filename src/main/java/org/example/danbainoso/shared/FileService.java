package org.example.danbainoso.shared;

import org.example.danbainoso.shared.models.FileTransfer;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

public interface FileService extends Remote {

    /**
     * ⭐ FIXED: Upload file chunk and return fileId
     * For first chunk (index 0), creates record and returns new ID
     * For subsequent chunks, returns existing ID for verification
     *
     * @param fileTransfer File metadata
     * @param chunk File data chunk
     * @param chunkIndex Current chunk index
     * @param totalChunks Total number of chunks
     * @return File ID (for first chunk, this is the newly created ID)
     */


    int uploadFileChunk(FileTransfer fileTransfer, byte[] chunk, int chunkIndex, int totalChunks) throws RemoteException;

    /**
     * Finalize file upload
     * @param fileId File ID
     * @return FileTransfer with complete info
     */
    FileTransfer finalizeUpload(int fileId) throws RemoteException;

    /**
     * Download file (in chunks)
     * @param fileId File ID
     * @param chunkIndex Chunk to download
     * @return Chunk data
     */
    byte[] downloadFileChunk(int fileId, int chunkIndex) throws RemoteException;

    /**
     * Get file metadata
     * @param fileId File ID
     * @return FileTransfer metadata
     */
    FileTransfer getFileInfo(int fileId) throws RemoteException;

    /**
     * Get files sent to a user
     * @param userId User ID
     * @param limit Max number of files
     * @return List of files
     */
    List<FileTransfer> getReceivedFiles(int userId, int limit) throws RemoteException;

    /**
     * Get files sent by a user
     * @param userId User ID
     * @param limit Max number of files
     * @return List of files
     */
    List<FileTransfer> getSentFiles(int userId, int limit) throws RemoteException;

    /**
     * Get files in a group
     * @param groupId Group ID
     * @param limit Max number of files
     * @return List of files
     */
    List<FileTransfer> getGroupFiles(int groupId, int limit) throws RemoteException;

    /**
     * Delete file
     * @param fileId File ID
     * @param userId User ID (must be sender)
     * @return true if deleted
     */
    boolean deleteFile(int fileId, int userId) throws RemoteException;

    /**
     * Get total chunk count for a file
     * @param fileSize File size in bytes
     * @return Number of chunks
     */
    int getChunkCount(long fileSize) throws RemoteException;

    List<FileTransfer> getFilesBetweenUsers(int userId1, int userId2, int limit) throws RemoteException;
}