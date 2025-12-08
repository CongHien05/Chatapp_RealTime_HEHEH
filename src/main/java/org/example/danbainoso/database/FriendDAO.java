package org.example.danbainoso.database;

import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class FriendDAO {

    /**
     * Add friend request (status = 'pending')
     */
    public boolean sendFriendRequest(int userId, int friendId) {
        // Check if already friends or request exists
        if (isFriend(userId, friendId) || hasPendingRequest(userId, friendId)) {
            return false;
        }

        String sql = "INSERT INTO friends (user_id, friend_id, status) VALUES (?, ?, 'pending')";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            pstmt.setInt(2, friendId);
            
            int affectedRows = pstmt.executeUpdate();
            if (affectedRows > 0) {
                LoggerUtil.info("Friend request sent: {} -> {}", userId, friendId);
                return true;
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error sending friend request", e);
        }
        return false;
    }

    /**
     * Accept friend request
     */
    public boolean acceptFriendRequest(int userId, int friendId) {
        String sql = "UPDATE friends SET status = 'accepted', accepted_at = CURRENT_TIMESTAMP " +
                     "WHERE user_id = ? AND friend_id = ? AND status = 'pending'";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, friendId);
            pstmt.setInt(2, userId);
            
            int affectedRows = pstmt.executeUpdate();
            if (affectedRows > 0) {
                // Also create reverse friendship
                createAcceptedFriendship(userId, friendId);
                LoggerUtil.info("Friend request accepted: {} <-> {}", userId, friendId);
                return true;
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error accepting friend request", e);
        }
        return false;
    }

    /**
     * Create accepted friendship (both directions)
     */
    private void createAcceptedFriendship(int userId, int friendId) {
        String sql = "INSERT INTO friends (user_id, friend_id, status, accepted_at) " +
                     "VALUES (?, ?, 'accepted', CURRENT_TIMESTAMP) " +
                     "ON DUPLICATE KEY UPDATE status = 'accepted', accepted_at = CURRENT_TIMESTAMP";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            pstmt.setInt(2, friendId);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            LoggerUtil.error("Error creating accepted friendship", e);
        }
    }

    /**
     * Remove friend (unfriend)
     */
    public boolean removeFriend(int userId, int friendId) {
        String sql = "DELETE FROM friends WHERE (user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            pstmt.setInt(2, friendId);
            pstmt.setInt(3, friendId);
            pstmt.setInt(4, userId);
            
            int affectedRows = pstmt.executeUpdate();
            if (affectedRows > 0) {
                LoggerUtil.info("Friend removed: {} <-> {}", userId, friendId);
                return true;
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error removing friend", e);
        }
        return false;
    }

    /**
     * Check if two users are friends (accepted)
     */
    public boolean isFriend(int userId, int friendId) {
        String sql = "SELECT COUNT(*) FROM friends " +
                     "WHERE ((user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)) " +
                     "AND status = 'accepted'";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            pstmt.setInt(2, friendId);
            pstmt.setInt(3, friendId);
            pstmt.setInt(4, userId);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error checking friendship", e);
        }
        return false;
    }

    /**
     * Check if there's a pending request
     */
    public boolean hasPendingRequest(int userId, int friendId) {
        String sql = "SELECT COUNT(*) FROM friends " +
                     "WHERE ((user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)) " +
                     "AND status = 'pending'";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            pstmt.setInt(2, friendId);
            pstmt.setInt(3, friendId);
            pstmt.setInt(4, userId);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error checking pending request", e);
        }
        return false;
    }

    /**
     * Get all friends of a user (accepted only)
     */
    public List<User> getFriends(int userId) {
        List<User> friends = new ArrayList<>();
        String sql = "SELECT DISTINCT u.* FROM users u " +
                     "INNER JOIN friends f ON ((f.friend_id = u.user_id AND f.user_id = ?) OR " +
                     "                          (f.user_id = u.user_id AND f.friend_id = ?)) " +
                     "WHERE f.status = 'accepted' AND u.user_id != ?";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            pstmt.setInt(2, userId);
            pstmt.setInt(3, userId);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    friends.add(mapResultSetToUser(rs));
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error getting friends", e);
        }
        return friends;
    }

    /**
     * Get pending friend requests for a user
     */
    public List<User> getPendingRequests(int userId) {
        List<User> requests = new ArrayList<>();
        String sql = "SELECT u.* FROM users u " +
                     "INNER JOIN friends f ON f.user_id = u.user_id " +
                     "WHERE f.friend_id = ? AND f.status = 'pending'";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    requests.add(mapResultSetToUser(rs));
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error getting pending requests", e);
        }
        return requests;
    }

    /**
     * Find user by email
     */
    public User findByEmail(String email) {
        String sql = "SELECT * FROM users WHERE email = ?";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setString(1, email);
            
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToUser(rs);
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error finding user by email", e);
        }
        return null;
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

