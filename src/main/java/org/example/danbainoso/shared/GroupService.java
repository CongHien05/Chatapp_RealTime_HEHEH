package org.example.danbainoso.shared;

import org.example.danbainoso.shared.models.Group;
import org.example.danbainoso.shared.models.Message;
import org.example.danbainoso.shared.models.User;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

public interface GroupService extends Remote {

    /**
     * Create a new group
     * @param group Group object with name and creator
     * @return true if created successfully
     */
    boolean createGroup(Group group) throws RemoteException;

    /**
     * Get group by ID
     * @param groupId Group ID
     * @return Group object or null
     */
    Group getGroupById(int groupId) throws RemoteException;

    /**
     * Get all groups
     * @return List of all groups
     */
    List<Group> getAllGroups() throws RemoteException;

    /**
     * Get groups that a user is member of
     * @param userId User ID
     * @return List of groups
     */
    List<Group> getUserGroups(int userId) throws RemoteException;

    /**
     * Add member to group
     * @param groupId Group ID
     * @param userId User ID to add
     * @param role Member role (admin or member)
     * @return true if added successfully
     */
    boolean addMember(int groupId, int userId, String role) throws RemoteException;

    /**
     * Remove member from group
     * @param groupId Group ID
     * @param userId User ID to remove
     * @return true if removed successfully
     */
    boolean removeMember(int groupId, int userId) throws RemoteException;

    /**
     * Get all members of a group
     * @param groupId Group ID
     * @return List of users
     */
    List<User> getGroupMembers(int groupId) throws RemoteException;

    /**
     * Check if user is member of group
     * @param groupId Group ID
     * @param userId User ID
     * @return true if user is member
     */
    boolean isMember(int groupId, int userId) throws RemoteException;

    /**
     * Send message to group
     * @param message Message object with group_id set
     * @return true if sent successfully
     */
    boolean sendGroupMessage(Message message) throws RemoteException;

    /**
     * Get messages in a group
     * @param groupId Group ID
     * @param limit Maximum number of messages
     * @return List of messages
     */
    List<Message> getGroupMessages(int groupId, int limit) throws RemoteException;

    /**
     * Update group name
     * @param groupId Group ID
     * @param newName New group name
     * @return true if updated successfully
     */
    boolean updateGroupName(int groupId, String newName) throws RemoteException;

    /**
     * Delete group
     * @param groupId Group ID
     * @return true if deleted successfully
     */
    boolean deleteGroup(int groupId) throws RemoteException;

    String getMemberRole(int groupId, int userId) throws RemoteException;
}