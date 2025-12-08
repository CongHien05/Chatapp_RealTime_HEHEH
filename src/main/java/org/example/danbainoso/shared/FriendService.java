package org.example.danbainoso.shared;

import org.example.danbainoso.shared.models.User;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

public interface FriendService extends Remote {

    /**
     * Send friend request by email
     * @param userId User ID who is sending the request
     * @param email Email of the user to add as friend
     * @return true if request sent successfully, false if user not found or already friends
     */
    boolean sendFriendRequestByEmail(int userId, String email) throws RemoteException;

    /**
     * Accept friend request
     * @param userId User ID who is accepting
     * @param friendId Friend ID who sent the request
     * @return true if accepted successfully
     */
    boolean acceptFriendRequest(int userId, int friendId) throws RemoteException;

    /**
     * Reject/Decline friend request
     * @param userId User ID who is rejecting
     * @param friendId Friend ID who sent the request
     * @return true if rejected successfully
     */
    boolean rejectFriendRequest(int userId, int friendId) throws RemoteException;

    /**
     * Remove friend (unfriend)
     * @param userId User ID
     * @param friendId Friend ID to remove
     * @return true if removed successfully
     */
    boolean removeFriend(int userId, int friendId) throws RemoteException;

    /**
     * Get all friends of a user
     * @param userId User ID
     * @return List of friends
     */
    List<User> getFriends(int userId) throws RemoteException;

    /**
     * Get pending friend requests for a user
     * @param userId User ID
     * @return List of users who sent friend requests
     */
    List<User> getPendingRequests(int userId) throws RemoteException;

    /**
     * Check if two users are friends
     * @param userId1 First user ID
     * @param userId2 Second user ID
     * @return true if they are friends
     */
    boolean isFriend(int userId1, int userId2) throws RemoteException;

    /**
     * Block a user
     * @param blockerId User ID who is blocking
     * @param blockedId User ID to block
     * @return true if blocked successfully
     */
    boolean blockUser(int blockerId, int blockedId) throws RemoteException;

    /**
     * Unblock a user
     * @param blockerId User ID who is unblocking
     * @param blockedId User ID to unblock
     * @return true if unblocked successfully
     */
    boolean unblockUser(int blockerId, int blockedId) throws RemoteException;

    /**
     * Check if user is blocked
     * @param blockerId User ID who might have blocked
     * @param blockedId User ID who might be blocked
     * @return true if blocked
     */
    boolean isBlocked(int blockerId, int blockedId) throws RemoteException;

    /**
     * Check if either user has blocked the other
     * @param userId1 First user ID
     * @param userId2 Second user ID
     * @return true if either has blocked the other
     */
    boolean isEitherBlocked(int userId1, int userId2) throws RemoteException;

    /**
     * Get list of blocked users
     * @param blockerId User ID
     * @return List of blocked users
     */
    List<User> getBlockedUsers(int blockerId) throws RemoteException;
}

