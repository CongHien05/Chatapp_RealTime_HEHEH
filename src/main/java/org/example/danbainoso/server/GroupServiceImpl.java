package org.example.danbainoso.server;

import org.example.danbainoso.database.GroupDAO;
import org.example.danbainoso.database.MessageDAO;
import org.example.danbainoso.shared.GroupService;
import org.example.danbainoso.shared.models.Group;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.List;

public class GroupServiceImpl extends UnicastRemoteObject implements GroupService {

    private final GroupDAO groupDAO;
    private final MessageDAO messageDAO;

    public GroupServiceImpl() throws RemoteException {
        super();
        this.groupDAO = new GroupDAO();
        this.messageDAO = new MessageDAO();
        LoggerUtil.info("GroupServiceImpl initialized");
    }

    @Override
    public boolean createGroup(Group group) throws RemoteException {
        try {
            if (group.getGroupName() == null || group.getGroupName().trim().isEmpty()) {
                LoggerUtil.warn("Group creation failed: name is empty");
                return false;
            }

            boolean success = groupDAO.createGroup(group);
            if (success) {
                LoggerUtil.info("Group created: {} by user {}",
                        group.getGroupName(), group.getCreatorId());
            }
            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error creating group", e);
            throw new RemoteException("Failed to create group", e);
        }
    }

    @Override
    public Group getGroupById(int groupId) throws RemoteException {
        try {
            Group group = groupDAO.findById(groupId);
            if (group != null) {
                // Load members
                List<User> members = groupDAO.getMembers(groupId);
                group.setMembers(members);
            }
            return group;
        } catch (Exception e) {
            LoggerUtil.error("Error getting group by ID", e);
            throw new RemoteException("Failed to get group", e);
        }
    }

    @Override
    public List<Group> getAllGroups() throws RemoteException {
        try {
            return groupDAO.findAll();
        } catch (Exception e) {
            LoggerUtil.error("Error getting all groups", e);
            throw new RemoteException("Failed to get groups", e);
        }
    }

    @Override
    public List<Group> getUserGroups(int userId) throws RemoteException {
        try {
            return groupDAO.findByUserId(userId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting user groups", e);
            throw new RemoteException("Failed to get user groups", e);
        }
    }

    @Override
    public boolean addMember(int groupId, int userId, String role) throws RemoteException {
        try {
            // Validate role
            if (!role.equals("admin") && !role.equals("member")) {
                role = "member";
            }

            boolean success = groupDAO.addMember(groupId, userId, role);
            if (success) {
                LoggerUtil.info("User {} added to group {} as {}", userId, groupId, role);
            }
            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error adding member to group", e);
            throw new RemoteException("Failed to add member", e);
        }
    }

    @Override
    public boolean removeMember(int groupId, int userId) throws RemoteException {
        try {
            boolean success = groupDAO.removeMember(groupId, userId);
            if (success) {
                LoggerUtil.info("User {} removed from group {}", userId, groupId);
            }
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error removing member from group", e);
            throw new RemoteException("Failed to remove member", e);
        }
    }

    @Override
    public List<User> getGroupMembers(int groupId) throws RemoteException {
        try {
            return groupDAO.getMembers(groupId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting group members", e);
            throw new RemoteException("Failed to get members", e);
        }
    }

    @Override
    public boolean isMember(int groupId, int userId) throws RemoteException {
        try {
            return groupDAO.isMember(groupId, userId);
        } catch (Exception e) {
            LoggerUtil.error("Error checking group membership", e);
            throw new RemoteException("Failed to check membership", e);
        }
    }

    @Override
    public boolean sendGroupMessage(Message message) throws RemoteException {
        try {
            // Validate that sender is member of the group
            if (message.getGroupId() == null) {
                LoggerUtil.warn("Group message failed: no group_id");
                return false;
            }

            if (!groupDAO.isMember(message.getGroupId(), message.getSenderId())) {
                LoggerUtil.warn("Group message failed: user {} not member of group {}",
                        message.getSenderId(), message.getGroupId());
                return false;
            }

            boolean success = messageDAO.saveMessage(message);
            if (success) {
                LoggerUtil.info("Group message sent to group {} from user {}",
                        message.getGroupId(), message.getSenderId());
            }
            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error sending group message", e);
            throw new RemoteException("Failed to send group message", e);
        }
    }

    @Override
    public List<Message> getGroupMessages(int groupId, int limit) throws RemoteException {
        try {
            System.out.println("=== GROUP SERVICE - Getting messages for group: " + groupId);

            List<Message> messages = messageDAO.getMessagesByGroupId(groupId, limit);

            System.out.println("=== GROUP SERVICE - Loaded " + messages.size() + " messages");

            if (!messages.isEmpty()) {
                Message first = messages.get(0);
                System.out.println("=== GROUP SERVICE - First message:");
                System.out.println("    ID: " + first.getMessageId());
                System.out.println("    Sender: " + first.getSenderId());
                System.out.println("    SenderName: '" + first.getSenderName() + "'");
                System.out.println("    Content: " + first.getContent());
            }

            return messages;
        } catch (Exception e) {
            LoggerUtil.error("Error getting group messages", e);
            throw new RemoteException("Failed to get group messages", e);
        }
    }
    @Override
    public boolean updateGroupName(int groupId, String newName) throws RemoteException {
        try {
            if (newName == null || newName.trim().isEmpty()) {
                return false;
            }

            boolean success = groupDAO.updateGroupName(groupId, newName);
            if (success) {
                LoggerUtil.info("Group {} name updated to {}", groupId, newName);
            }
            return success;

        } catch (Exception e) {
            LoggerUtil.error("Error updating group name", e);
            throw new RemoteException("Failed to update group name", e);
        }
    }

    @Override
    public boolean deleteGroup(int groupId) throws RemoteException {
        try {
            boolean success = groupDAO.deleteGroup(groupId);
            if (success) {
                LoggerUtil.info("Group {} deleted", groupId);
            }
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error deleting group", e);
            throw new RemoteException("Failed to delete group", e);
        }
    }

    @Override
    public String getMemberRole(int groupId, int userId) throws RemoteException {
        try {
            return groupDAO.getMemberRole(groupId, userId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting member role", e);
            throw new RemoteException("Failed to get member role", e);
        }
    }
}