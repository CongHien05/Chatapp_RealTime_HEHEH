package org.example.danbainoso.database;

import org.example.danbainoso.shared.models.Group;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class GroupDAO {

    private final UserDAO userDAO = new UserDAO();

    /**
     * Create a new group
     */
    public boolean createGroup(Group group) {
        String sql = "INSERT INTO groups (group_name, creator_id) VALUES (?, ?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            pstmt.setString(1, group.getGroupName());
            pstmt.setInt(2, group.getCreatorId());

            int affectedRows = pstmt.executeUpdate();

            if (affectedRows > 0) {
                try (ResultSet rs = pstmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        group.setGroupId(rs.getInt(1));
                    }
                }

                // Automatically add creator as admin member
                addMember(group.getGroupId(), group.getCreatorId(), "admin");

                LoggerUtil.info("Group created: {} by user {}", group.getGroupName(), group.getCreatorId());
                return true;
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error creating group", e);
        }
        return false;
    }

    /**
     * Get group by ID
     */
    public Group findById(int groupId) {
        String sql = "SELECT g.*, u.username as creator_name " +
                "FROM groups g " +
                "JOIN users u ON g.creator_id = u.user_id " +
                "WHERE g.group_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return extractGroupFromResultSet(rs);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error finding group by ID", e);
        }
        return null;
    }

    /**
     * Get all groups
     */
    public List<Group> findAll() {
        List<Group> groups = new ArrayList<>();
        String sql = "SELECT g.*, u.username as creator_name " +
                "FROM groups g " +
                "JOIN users u ON g.creator_id = u.user_id " +
                "ORDER BY g.created_at DESC";

        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            while (rs.next()) {
                groups.add(extractGroupFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting all groups", e);
        }
        return groups;
    }

    /**
     * Get groups that a user is member of
     */


    public List<Group> findByUserId(int userId) {
        List<Group> groups = new ArrayList<>();

        // CÂU SQL MỚI: Dùng JOIN và GROUP BY để đếm số lượng thành viên trong 1 truy vấn
        String sql = "SELECT g.group_id, g.group_name, g.creator_id, g.created_at, " +
                "u.username as creator_name, " +
                "COUNT(gm_count.user_id) AS member_count " + // Đếm số thành viên
                "FROM group_members gm " +
                "JOIN groups g ON gm.group_id = g.group_id " +
                "JOIN users u ON g.creator_id = u.user_id " +
                "LEFT JOIN group_members gm_count ON g.group_id = gm_count.group_id " + // Join lần nữa để đếm
                "WHERE gm.user_id = ? " +
                "GROUP BY g.group_id, g.group_name, g.creator_id, g.created_at, u.username " + // Phải GROUP BY tất cả các trường
                "ORDER BY g.group_name";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                // 1. Trích xuất thông tin cơ bản
                Group group = extractGroupFromResultSet(rs);

                // 2. Gán số lượng thành viên (đã được đếm sẵn)
                group.setMemberCount(rs.getInt("member_count"));

                groups.add(group);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting groups for user", e);
        }
        return groups;
    }

    /**
     * Add member to group
     */
    public boolean addMember(int groupId, int userId, String role) {
        String sql = "INSERT INTO group_members (group_id, user_id, role) VALUES (?, ?, ?)";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            pstmt.setInt(2, userId);
            pstmt.setString(3, role);

            return pstmt.executeUpdate() > 0;

        } catch (SQLException e) {
            LoggerUtil.error("Error adding member to group", e);
        }
        return false;
    }

    /**
     * Remove member from group
     */
    public boolean removeMember(int groupId, int userId) {
        String sql = "DELETE FROM group_members WHERE group_id = ? AND user_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            pstmt.setInt(2, userId);

            return pstmt.executeUpdate() > 0;

        } catch (SQLException e) {
            LoggerUtil.error("Error removing member from group", e);
        }
        return false;
    }

    /**
     * Get all members of a group
     */
    public List<User> getMembers(int groupId) {
        List<User> members = new ArrayList<>();
        String sql = "SELECT u.* " +
                "FROM users u " +
                "JOIN group_members gm ON u.user_id = gm.user_id " +
                "WHERE gm.group_id = ? " +
                "ORDER BY gm.role DESC, u.username";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                members.add(extractUserFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting group members", e);
        }
        return members;
    }

    /**
     * Check if user is member of group
     */
    public boolean isMember(int groupId, int userId) {
        String sql = "SELECT COUNT(*) FROM group_members WHERE group_id = ? AND user_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            pstmt.setInt(2, userId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return rs.getInt(1) > 0;
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error checking group membership", e);
        }
        return false;
    }

    /**
     * Get member count
     */
    public int getMemberCount(int groupId) {
        String sql = "SELECT COUNT(*) FROM group_members WHERE group_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return rs.getInt(1);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting member count", e);
        }
        return 0;
    }

    /**
     * Delete group
     */
    public boolean deleteGroup(int groupId) {
        String sql = "DELETE FROM groups WHERE group_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            return pstmt.executeUpdate() > 0;

        } catch (SQLException e) {
            LoggerUtil.error("Error deleting group", e);
        }
        return false;
    }

    /**
     * Update group name
     */
    public boolean updateGroupName(int groupId, String newName) {
        String sql = "UPDATE groups SET group_name = ? WHERE group_id = ?";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setString(1, newName);
            pstmt.setInt(2, groupId);

            return pstmt.executeUpdate() > 0;

        } catch (SQLException e) {
            LoggerUtil.error("Error updating group name", e);
        }
        return false;
    }

    /**
     * Extract Group from ResultSet
     */

    private Group extractGroupFromResultSet(ResultSet rs) throws SQLException {
        Group group = new Group();
        group.setGroupId(rs.getInt("group_id"));
        group.setGroupName(rs.getString("group_name"));
        group.setCreatorId(rs.getInt("creator_id"));
        group.setCreatedAt(rs.getTimestamp("created_at"));

        try {
            group.setCreatorName(rs.getString("creator_name"));
        } catch (SQLException ignored) {}

        // XÓA DÒNG NÀY ĐI:
        // group.setMemberCount(getMemberCount(group.getGroupId()));

        return group;
    }

    public String getMemberRole(int groupId, int userId) {
        String sql = "SELECT role FROM group_members WHERE group_id = ? AND user_id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, groupId);
            pstmt.setInt(2, userId);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("role");
                }
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error getting member role for user " + userId + " in group " + groupId, e);
        }
        return null; // Trả về null nếu không phải là thành viên
    }

    /**
     * Extract User from ResultSet
     */
    private User extractUserFromResultSet(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getInt("user_id"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setFullName(rs.getString("full_name"));
        user.setAvatarUrl(rs.getString("avatar_url"));

        String statusStr = rs.getString("status");
        user.setStatus(User.UserStatus.valueOf(statusStr.toUpperCase()));

        user.setCreatedAt(rs.getTimestamp("created_at"));
        user.setLastLogin(rs.getTimestamp("last_login"));

        return user;
    }
}