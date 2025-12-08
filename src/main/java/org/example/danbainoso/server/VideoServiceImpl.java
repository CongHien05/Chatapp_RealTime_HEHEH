package org.example.danbainoso.server;

import org.example.danbainoso.shared.VideoService;
import org.example.danbainoso.shared.models.CallRequest;
import org.example.danbainoso.utils.LoggerUtil;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class VideoServiceImpl extends UnicastRemoteObject implements VideoService {
    private WebSocketServer webSocketServer;

    private Connection conn;

    public VideoServiceImpl() throws RemoteException {

        super();
        LoggerUtil.info("🆕 VideoServiceImpl v2.0 initializing..."); // <-- Thêm dòng này
        try {
            conn = org.example.danbainoso.database.DatabaseConnection.getConnection();
            LoggerUtil.info("VideoServiceImpl initialized");
        } catch (SQLException e) {
            LoggerUtil.error("Failed to initialize VideoServiceImpl", e);
            throw new RemoteException("Database connection failed", e);
        }
    }

    @Override
    public CallRequest initiateCall(int callerId, int receiverId, CallRequest.CallType callType) throws RemoteException {
        String sql = "INSERT INTO call_history (caller_id, receiver_id, call_type, status, started_at) " +
                "VALUES (?, ?, ?, 'pending', CURRENT_TIMESTAMP)";

        try (PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            pstmt.setInt(1, callerId);
            pstmt.setInt(2, receiverId);
            pstmt.setString(3, callType.name().toLowerCase());

            int affected = pstmt.executeUpdate();

            if (affected > 0) {
                try (ResultSet rs = pstmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        int callId = rs.getInt(1);
                        CallRequest call = new CallRequest(callerId, receiverId, callType);
                        call.setCallId(callId);
                        call.setStatus(CallRequest.CallStatus.PENDING);

                        LoggerUtil.info("✓ Call {} initiated: {} from user {} to user {}",
                                callId, callType, callerId, receiverId);

                        // ✨ THÊM DÒNG NÀY - GỬI NOTIFICATION
                        sendIncomingCallNotification(callId, callerId, receiverId);

                        return call;
                    }
                }
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error initiating call", e);
            throw new RemoteException("Failed to initiate call", e);
        }
        return null;
    }

    private void verifyCallInDatabase(int callId) {
        String sql = "SELECT call_id, status, started_at FROM call_history WHERE call_id = ?";
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, callId);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                String status = rs.getString("status");
                Timestamp startedAt = rs.getTimestamp("started_at");
                LoggerUtil.info("✓ Verified call {} in DB - status: {}, started_at: {}",
                        callId, status, startedAt);
            } else {
                LoggerUtil.error("✗ Call {} NOT FOUND in database!", callId);
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error verifying call", e);
        }
    }

    @Override
    public boolean acceptCall(int callId) throws RemoteException {
        // FIX: Đổi status thành 'accepted' thay vì 'completed'
        String sql = "UPDATE call_history SET status = 'accepted' " +
                "WHERE call_id = ? AND status = 'pending'";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, callId);
            int affected = pstmt.executeUpdate();
            boolean success = affected > 0;

            if (success) {
                LoggerUtil.info("✓ Call {} ACCEPTED - status changed from 'pending' to 'accepted'", callId);
                verifyCallInDatabase(callId);
            } else {
                LoggerUtil.warn("✗ Call {} NOT accepted - checking current status...", callId);

                // Debug: Check current status
                String checkSql = "SELECT status FROM call_history WHERE call_id = ?";

                try (PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
                    checkStmt.setInt(1, callId);
                    ResultSet rs = checkStmt.executeQuery();
                    if (rs.next()) {
                        String currentStatus = rs.getString("status");
                        LoggerUtil.warn("Current status of call {}: {}", callId, currentStatus);
                    } else {
                        LoggerUtil.error("Call {} not found in database!", callId);
                    }
                }
            }
            return success;

        } catch (SQLException e) {
            LoggerUtil.error("Error accepting call", e);
            throw new RemoteException("Failed to accept call", e);
        }
    }


    @Override
    public boolean rejectCall(int callId) throws RemoteException {
        String sql = "UPDATE call_history SET status = 'rejected', ended_at = CURRENT_TIMESTAMP " +
                "WHERE call_id = ? AND status = 'pending'";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, callId);
            boolean success = pstmt.executeUpdate() > 0;

            if (success) {
                LoggerUtil.info("Call {} rejected", callId);

                // ⭐ Broadcast call_rejected notification to caller
                broadcastCallRejected(callId);
            } else {
                LoggerUtil.warn("Call {} could not be rejected (may not be pending)", callId);
            }
            return success;

        } catch (SQLException e) {
            LoggerUtil.error("Error rejecting call", e);
            throw new RemoteException("Failed to reject call", e);
        }
    }


    /**
     * ⭐ Broadcast call ended notification to both participants
     */
    private void broadcastCallEnded(int callId, int duration) {
        LoggerUtil.info("📡 broadcastCallEnded START: callId={}, duration={}", callId, duration);

        try {
            // Get call info
            CallRequest call = getCallById(callId);

            if (call == null) {
                LoggerUtil.warn("⚠ Call {} not found in DB", callId);
                return;
            }

            int callerId = call.getCallerId();
            int receiverId = call.getReceiverId();

            LoggerUtil.info("📞 Broadcasting to: caller={}, receiver={}", callerId, receiverId);

            // Create message
            java.util.Map<String, Object> notification = new java.util.HashMap<>();
            notification.put("type", "call_ended");
            notification.put("callId", callId);
            notification.put("duration", duration);
            notification.put("reason", "Call ended");
            notification.put("timestamp", System.currentTimeMillis());

            // Send to both
            LoggerUtil.info("📤 Sending to caller {}...", callerId);
            WebSocketServer.sendToUser(callerId, notification);

            LoggerUtil.info("📤 Sending to receiver {}...", receiverId);
            WebSocketServer.sendToUser(receiverId, notification);

            LoggerUtil.info("✅ broadcastCallEnded COMPLETE");

        } catch (Exception e) {
            LoggerUtil.error("❌ Exception in broadcastCallEnded", e);
            e.printStackTrace();
        }
    }


    /**
     * ⭐ Broadcast call rejected notification to caller only
     */
    private void broadcastCallRejected(int callId) {
        try {
            // Get call info
            CallRequest call = getCallById(callId);

            if (call == null) {
                LoggerUtil.warn("Call {} not found, cannot broadcast call_rejected", callId);
                return;
            }

            int callerId = call.getCallerId();
            String receiverName = call.getReceiverName();

            LoggerUtil.info("📞 Broadcasting call_rejected for call {} to caller {}",
                    callId, callerId);

            // Create notification message
            java.util.Map<String, Object> notification = new java.util.HashMap<>();
            notification.put("type", "call_rejected");
            notification.put("callId", callId);
            notification.put("reason", receiverName + " declined the call");
            notification.put("timestamp", System.currentTimeMillis());

            // ⭐ Send to caller only using static method
            WebSocketServer.sendToUser(callerId, notification);

            LoggerUtil.info("✓ call_rejected broadcast sent to caller");

        } catch (Exception e) {
            LoggerUtil.error("❌ Failed to broadcast call_rejected", e);
        }
    }

    @Override
    public boolean endCall(int callId, int duration) throws RemoteException {
        LoggerUtil.info("🔴 endCall called: callId={}, duration={}s", callId, duration);

        String sql = "UPDATE call_history SET status = 'completed', duration = ?, ended_at = CURRENT_TIMESTAMP " +
                "WHERE call_id = ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, duration);
            pstmt.setInt(2, callId);

            int rowsAffected = pstmt.executeUpdate();
            boolean success = rowsAffected > 0;

            LoggerUtil.info("✓ DB update result: {} rows affected", rowsAffected);

            if (success) {
                LoggerUtil.info("✓ Call {} ended in DB, duration: {}s", callId, duration);

                // ⭐ Broadcast NGAY
                try {
                    broadcastCallEnded(callId, duration);
                } catch (Exception e) {
                    LoggerUtil.error("❌ Failed to broadcast", e);
                }
            } else {
                LoggerUtil.warn("⚠ Failed to update call {} in DB", callId);
            }

            return success;

        } catch (SQLException e) {
            LoggerUtil.error("❌ SQL error ending call {}", callId, e);
            throw new RemoteException("Failed to end call", e);
        }
    }



    @Override
    public CallRequest getCallById(int callId) throws RemoteException {
        String sql = "SELECT ch.*, " +
                "u1.full_name as caller_name, " +
                "u2.full_name as receiver_name " +
                "FROM call_history ch " +
                "JOIN users u1 ON ch.caller_id = u1.user_id " +
                "JOIN users u2 ON ch.receiver_id = u2.user_id " +
                "WHERE ch.call_id = ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, callId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                CallRequest call = extractCallFromResultSet(rs);
                LoggerUtil.debug("Retrieved call {}: status={}", callId, call.getStatus());
                return call;
            } else {
                LoggerUtil.warn("Call {} not found in database", callId);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting call by ID", e);
            throw new RemoteException("Failed to get call", e);
        }
        return null;
    }

    @Override
    public List<CallRequest> getPendingCalls(int userId) throws RemoteException {
        List<CallRequest> calls = new ArrayList<>();
        String sql = "SELECT ch.*, " +
                "u1.full_name as caller_name, " +
                "u2.full_name as receiver_name " +
                "FROM call_history ch " +
                "JOIN users u1 ON ch.caller_id = u1.user_id " +
                "JOIN users u2 ON ch.receiver_id = u2.user_id " +
                "WHERE ch.receiver_id = ? AND ch.status = 'pending' " +
                "ORDER BY ch.started_at DESC";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                calls.add(extractCallFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting pending calls", e);
            throw new RemoteException("Failed to get pending calls", e);
        }
        return calls;
    }

    @Override
    public List<CallRequest> getCallHistory(int userId, int limit) throws RemoteException {
        List<CallRequest> calls = new ArrayList<>();
        String sql = "SELECT ch.*, " +
                "u1.full_name as caller_name, " +
                "u2.full_name as receiver_name " +
                "FROM call_history ch " +
                "JOIN users u1 ON ch.caller_id = u1.user_id " +
                "JOIN users u2 ON ch.receiver_id = u2.user_id " +
                "WHERE ch.caller_id = ? OR ch.receiver_id = ? " +
                "ORDER BY ch.started_at DESC " +
                "LIMIT ?";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId);
            pstmt.setInt(2, userId);
            pstmt.setInt(3, limit);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                calls.add(extractCallFromResultSet(rs));
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting call history", e);
            throw new RemoteException("Failed to get call history", e);
        }
        return calls;
    }

    @Override
    public CallRequest getActiveCall(int userId) throws RemoteException {
        // FIX: Tìm call với status = 'accepted' (đang active)
        String sql = "SELECT ch.*, " +
                "u1.full_name as caller_name, " +
                "u2.full_name as receiver_name " +
                "FROM call_history ch " +
                "JOIN users u1 ON ch.caller_id = u1.user_id " +
                "JOIN users u2 ON ch.receiver_id = u2.user_id " +
                "WHERE (ch.caller_id = ? OR ch.receiver_id = ?) " +
                "AND ch.status = 'accepted' AND ch.ended_at IS NULL " +
                "ORDER BY ch.started_at DESC LIMIT 1";

        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, userId);
            pstmt.setInt(2, userId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return extractCallFromResultSet(rs);
            }

        } catch (SQLException e) {
            LoggerUtil.error("Error getting active call", e);
            throw new RemoteException("Failed to get active call", e);
        }
        return null;
    }

    private CallRequest extractCallFromResultSet(ResultSet rs) throws SQLException {
        CallRequest call = new CallRequest();
        call.setCallId(rs.getInt("call_id"));
        call.setCallerId(rs.getInt("caller_id"));
        call.setReceiverId(rs.getInt("receiver_id"));

        String typeStr = rs.getString("call_type");
        call.setCallType(CallRequest.CallType.valueOf(typeStr.toUpperCase()));

        // FIX: Map database status to enum correctly
        String statusStr = rs.getString("status").toUpperCase();
        try {
            call.setStatus(CallRequest.CallStatus.valueOf(statusStr));
        } catch (IllegalArgumentException e) {
            LoggerUtil.warn("Unknown status '{}' for call {}, defaulting to PENDING",
                    statusStr, rs.getInt("call_id"));
            call.setStatus(CallRequest.CallStatus.PENDING);
        }

        call.setDuration(rs.getInt("duration"));
        call.setStartedAt(rs.getTimestamp("started_at"));
        call.setEndedAt(rs.getTimestamp("ended_at"));

        try {
            call.setCallerName(rs.getString("caller_name"));
            call.setReceiverName(rs.getString("receiver_name"));
        } catch (SQLException ignored) {}

        return call;
    }


    public void setWebSocketServer(WebSocketServer webSocketServer) {
        this.webSocketServer = webSocketServer;
        LoggerUtil.info("✓ WebSocketServer reference set in VideoServiceImpl");
    }

    /**
     * Send incoming call notification via WebSocket
     */
    private void sendIncomingCallNotification(int callId, int callerId, int receiverId) {
        if (webSocketServer == null) {
            LoggerUtil.warn("⚠️ WebSocketServer not set, cannot send call notification!");
            return;
        }

        try {
            // Get caller name
            String callerName = getCallerName(callerId);

            LoggerUtil.info("📞 Sending incoming call notification to user {} from {} (callId: {})",
                    receiverId, callerName, callId);

            // Send via WebSocket
            webSocketServer.pushIncomingCall(receiverId, callerId, callerName, callId);

            LoggerUtil.info("✓ Call notification sent successfully");

        } catch (Exception e) {
            LoggerUtil.error("❌ Failed to send call notification", e);
        }
    }

    /**
     * Get caller's full name from database
     */
    private String getCallerName(int userId) {
        String sql = "SELECT full_name FROM users WHERE user_id = ?";
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, userId);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                return rs.getString("full_name");
            }
        } catch (SQLException e) {
            LoggerUtil.error("Error getting caller name", e);
        }
        return "Unknown User";
    }

}

