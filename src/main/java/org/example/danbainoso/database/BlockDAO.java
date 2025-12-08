package org.example.danbainoso.database;

import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class BlockDAO {

    /**
     * Block a user
     */
    public boolean blockUser(int blockerId, int blockedId) {
        // Remove friendship if exists
        FriendDAO friendDAO = new FriendDAO();
        friendDAO.removeFriend(blockerId, blockedId);
        
        String sql = "INSERT INTO blocks (blocker_id, blocked_id) VALUES (?, ?) " +
                     "ON DUPLICATE KEY UPDATE created_at = CURRENT_TIMESTAMP";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, blockerId);
            pstmt.setInt(2, blockedId);
            
            int affectedRows = pstmt.executeUpdate();
            if (affectedRows > 0) {
                LoggerUtil.info("User blocked: {} blocked {}", blockerId, blockedId);
                return true;
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error blocking user", e);
        }
        return false;
    }

    /**
     * Unblock a user
     */
    public boolean unblockUser(int blockerId, int blockedId) {
        String sql = "DELETE FROM blocks WHERE blocker_id = ? AND blocked_id = ?";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, blockerId);
            pstmt.setInt(2, blockedId);
            
            int affectedRows = pstmt.executeUpdate();
            if (affectedRows > 0) {
                LoggerUtil.info("User unblocked: {} unblocked {}", blockerId, blockedId);
                return true;
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error unblocking user", e);
        }
        return false;
    }

    /**
     * Check if user is blocked
     */
    public boolean isBlocked(int blockerId, int blockedId) {
        String sql = "SELECT COUNT(*) FROM blocks WHERE blocker_id = ? AND blocked_id = ?";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, blockerId);
            pstmt.setInt(2, blockedId);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error checking block status", e);
        }
        return false;
    }

    /**
     * Check if either user has blocked the other (bidirectional check)
     */
    public boolean isEitherBlocked(int userId1, int userId2) {
        return isBlocked(userId1, userId2) || isBlocked(userId2, userId1);
    }

    /**
     * Get list of blocked users
     */
    public List<User> getBlockedUsers(int blockerId) {
        List<User> blocked = new ArrayList<>();
        String sql = "SELECT u.* FROM users u " +
                     "INNER JOIN blocks b ON b.blocked_id = u.user_id " +
                     "WHERE b.blocker_id = ?";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, blockerId);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    blocked.add(mapResultSetToUser(rs));
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error getting blocked users", e);
        }
        return blocked;
    }

    /**
     * Map ResultSet to User object
     */
    private User mapResultSetToUser(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getInt("user_id"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setFullName(rs.getString("full_name"));
        user.setAvatarUrl(rs.getString("avatar_url"));
        
        String statusStr = rs.getString("status");
        if (statusStr != null) {
            try {
                user.setStatus(User.UserStatus.valueOf(statusStr.toUpperCase()));
            } catch (IllegalArgumentException e) {
                user.setStatus(User.UserStatus.OFFLINE);
            }
        }
        
        user.setCreatedAt(rs.getTimestamp("created_at"));
        user.setLastLogin(rs.getTimestamp("last_login"));
        return user;
    }
}

