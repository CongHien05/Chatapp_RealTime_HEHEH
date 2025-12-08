package org.example.danbainoso.server;

import org.example.danbainoso.database.BlockDAO;
import org.example.danbainoso.database.FriendDAO;
import org.example.danbainoso.shared.FriendService;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.List;

public class FriendServiceImpl extends UnicastRemoteObject implements FriendService {

    private final FriendDAO friendDAO;
    private final BlockDAO blockDAO;
    private WebSocketServer wsServer;

    public FriendServiceImpl() throws RemoteException {
        super();
        this.friendDAO = new FriendDAO();
        this.blockDAO = new BlockDAO();
        LoggerUtil.info("FriendServiceImpl initialized");
    }

    public void setWebSocketServer(WebSocketServer wsServer) {
        this.wsServer = wsServer;
    }

    @Override
    public boolean sendFriendRequestByEmail(int userId, String email) throws RemoteException {
        try {
            // Find user by email
            User friend = friendDAO.findByEmail(email);
            if (friend == null) {
                LoggerUtil.warn("User not found with email: {}", email);
                return false;
            }

            if (friend.getUserId() == userId) {
                LoggerUtil.warn("Cannot add yourself as friend");
                return false;
            }

            // Check if already blocked
            if (blockDAO.isEitherBlocked(userId, friend.getUserId())) {
                LoggerUtil.warn("Cannot add friend: user is blocked");
                return false;
            }

            boolean success = friendDAO.sendFriendRequest(userId, friend.getUserId());
            
            // Send WebSocket notification to the friend
            if (success && wsServer != null) {
                org.example.danbainoso.database.UserDAO userDAO = new org.example.danbainoso.database.UserDAO();
                User requester = userDAO.findById(userId);
                if (requester != null) {
                    java.util.Map<String, Object> notification = new java.util.HashMap<>();
                    notification.put("type", "friend_request");
                    notification.put("requesterId", userId);
                    notification.put("requesterName", requester.getFullName());
                    notification.put("requesterUsername", requester.getUsername());
                    notification.put("timestamp", System.currentTimeMillis());
                    
                    WebSocketServer.sendToUser(friend.getUserId(), notification);
                    LoggerUtil.info("Sent friend request notification to user {}", friend.getUserId());
                }
            }
            
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error sending friend request by email", e);
            throw new RemoteException("Error sending friend request", e);
        }
    }

    @Override
    public boolean acceptFriendRequest(int userId, int friendId) throws RemoteException {
        try {
            boolean success = friendDAO.acceptFriendRequest(userId, friendId);
            
            // Send notification to the requester that request was accepted
            if (success && wsServer != null) {
                org.example.danbainoso.database.UserDAO userDAO = new org.example.danbainoso.database.UserDAO();
                User accepter = userDAO.findById(userId);
                if (accepter != null) {
                    java.util.Map<String, Object> notification = new java.util.HashMap<>();
                    notification.put("type", "friend_request_accepted");
                    notification.put("accepterId", userId);
                    notification.put("accepterName", accepter.getFullName());
                    notification.put("timestamp", System.currentTimeMillis());
                    
                    WebSocketServer.sendToUser(friendId, notification);
                    LoggerUtil.info("Sent friend request accepted notification to user {}", friendId);
                }
            }
            
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error accepting friend request", e);
            throw new RemoteException("Error accepting friend request", e);
        }
    }

    @Override
    public boolean rejectFriendRequest(int userId, int friendId) throws RemoteException {
        try {
            // Remove the pending friend request
            return friendDAO.removeFriend(friendId, userId);
        } catch (Exception e) {
            LoggerUtil.error("Error rejecting friend request", e);
            throw new RemoteException("Error rejecting friend request", e);
        }
    }

    @Override
    public boolean removeFriend(int userId, int friendId) throws RemoteException {
        try {
            return friendDAO.removeFriend(userId, friendId);
        } catch (Exception e) {
            LoggerUtil.error("Error removing friend", e);
            throw new RemoteException("Error removing friend", e);
        }
    }

    @Override
    public List<User> getFriends(int userId) throws RemoteException {
        try {
            return friendDAO.getFriends(userId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting friends", e);
            throw new RemoteException("Error getting friends", e);
        }
    }

    @Override
    public List<User> getPendingRequests(int userId) throws RemoteException {
        try {
            return friendDAO.getPendingRequests(userId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting pending requests", e);
            throw new RemoteException("Error getting pending requests", e);
        }
    }

    @Override
    public boolean isFriend(int userId1, int userId2) throws RemoteException {
        try {
            return friendDAO.isFriend(userId1, userId2);
        } catch (Exception e) {
            LoggerUtil.error("Error checking friendship", e);
            throw new RemoteException("Error checking friendship", e);
        }
    }

    @Override
    public boolean blockUser(int blockerId, int blockedId) throws RemoteException {
        try {
            boolean success = blockDAO.blockUser(blockerId, blockedId);
            
            if (success && wsServer != null) {
                // Get blocker info
                org.example.danbainoso.database.UserDAO userDAO = new org.example.danbainoso.database.UserDAO();
                User blocker = userDAO.findById(blockerId);
                
                // Send notification to blocked user
                java.util.Map<String, Object> notification = new java.util.HashMap<>();
                notification.put("type", "user_blocked");
                notification.put("blockerId", blockerId);
                notification.put("blockerName", blocker != null ? blocker.getFullName() : "Unknown");
                notification.put("timestamp", System.currentTimeMillis());
                
                WebSocketServer.sendToUser(blockedId, notification);
                LoggerUtil.info("Sent block notification to user {}", blockedId);
            }
            
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error blocking user", e);
            throw new RemoteException("Error blocking user", e);
        }
    }

    @Override
    public boolean unblockUser(int blockerId, int blockedId) throws RemoteException {
        try {
            boolean success = blockDAO.unblockUser(blockerId, blockedId);
            
            if (success && wsServer != null) {
                // Get blocker info
                org.example.danbainoso.database.UserDAO userDAO = new org.example.danbainoso.database.UserDAO();
                User blocker = userDAO.findById(blockerId);
                
                // Send notification to unblocked user
                java.util.Map<String, Object> notification = new java.util.HashMap<>();
                notification.put("type", "user_unblocked");
                notification.put("blockerId", blockerId);
                notification.put("blockerName", blocker != null ? blocker.getFullName() : "Unknown");
                notification.put("timestamp", System.currentTimeMillis());
                
                WebSocketServer.sendToUser(blockedId, notification);
                LoggerUtil.info("Sent unblock notification to user {}", blockedId);
            }
            
            return success;
        } catch (Exception e) {
            LoggerUtil.error("Error unblocking user", e);
            throw new RemoteException("Error unblocking user", e);
        }
    }

    @Override
    public boolean isBlocked(int blockerId, int blockedId) throws RemoteException {
        try {
            return blockDAO.isBlocked(blockerId, blockedId);
        } catch (Exception e) {
            LoggerUtil.error("Error checking block status", e);
            throw new RemoteException("Error checking block status", e);
        }
    }

    @Override
    public boolean isEitherBlocked(int userId1, int userId2) throws RemoteException {
        try {
            return blockDAO.isEitherBlocked(userId1, userId2);
        } catch (Exception e) {
            LoggerUtil.error("Error checking if either blocked", e);
            throw new RemoteException("Error checking if either blocked", e);
        }
    }

    @Override
    public List<User> getBlockedUsers(int blockerId) throws RemoteException {
        try {
            return blockDAO.getBlockedUsers(blockerId);
        } catch (Exception e) {
            LoggerUtil.error("Error getting blocked users", e);
            throw new RemoteException("Error getting blocked users", e);
        }
    }
}

