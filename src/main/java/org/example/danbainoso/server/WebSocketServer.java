package org.example.danbainoso.server;

import com.google.gson.Gson;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;
import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket Server for real-time push notifications AND video streaming
 */
public class WebSocketServer extends org.java_websocket.server.WebSocketServer {

    private final int port;
    private static final Map<Integer, WebSocket> userConnections = new ConcurrentHashMap<>();

    // ⭐ NEW: Track active calls for video relay
    private final Map<Integer, CallSession> activeCalls = new ConcurrentHashMap<>();

    private final Gson gson = new Gson();

    /**
     * Represents an active video call session
     */
    private static class CallSession {
        int callId;
        int user1;
        int user2;

        CallSession(int callId, int user1, int user2) {
            this.callId = callId;
            this.user1 = user1;
            this.user2 = user2;
        }

        int getOtherUser(int userId) {
            return userId == user1 ? user2 : user1;
        }

        boolean hasUser(int userId) {
            return userId == user1 || userId == user2;
        }
    }

    public WebSocketServer() {
        super(new InetSocketAddress(Config.getWebSocketHost(), Config.getWebSocketPort()));
        this.port = Config.getWebSocketPort();
        LoggerUtil.info("WebSocket server initialized on {}:{}", Config.getWebSocketHost(), this.port);
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        LoggerUtil.info("New WebSocket connection: {}", conn.getRemoteSocketAddress());
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        // Remove user from connections
        Integer userId = getUserIdFromConnection(conn);
        if (userId != null) {
            userConnections.remove(userId);

            // ⭐ Remove from active calls
            activeCalls.values().removeIf(call -> call.hasUser(userId));

            LoggerUtil.info("User {} disconnected from WebSocket", userId);
        }
    }

    @Override
    public void onMessage(WebSocket conn, String message) {
        try {
            Map<String, Object> data = gson.fromJson(message, Map.class);
            String type = (String) data.get("type");

            switch (type) {
                case "register":
                    handleRegister(conn, data);
                    break;
                case "video_register":
                    handleVideoRegister(conn, data);
                    break;
                case "ping":
                    handlePing(conn);
                    break;

                // ⭐ [MỚI] XỬ LÝ CHUYỂN TIẾP THỦ NGỮ (SIGN LANGUAGE)
                case "sign_language_detected":
                    handleSignLanguageRelay(conn, data, message);
                    break;

                default:
                    LoggerUtil.warn("Unknown message type: {}", type);
            }

        } catch (Exception e) {
            LoggerUtil.error("Error processing WebSocket message", e);
        }
    }


    private void handleSignLanguageRelay(WebSocket conn, Map<String, Object> data, String rawMessage) {
        Integer senderId = getUserIdFromConnection(conn);

        if (senderId == null) return;

        // Tìm xem user này đang trong cuộc gọi nào
        CallSession call = findCallByUser(senderId);

        if (call != null) {
            // Lấy ID người kia
            int receiverId = call.getOtherUser(senderId);

            // Lấy kết nối của người kia
            WebSocket receiverConn = userConnections.get(receiverId);

            if (receiverConn != null && receiverConn.isOpen()) {
                // Chuyển nguyên văn tin nhắn JSON sang cho người kia
                receiverConn.send(rawMessage);
                 LoggerUtil.info("Đã chuyển tiếp thủ ngữ từ {} sang {}", senderId, receiverId);
            }
        } else {
             LoggerUtil.warn("User {} gửi thủ ngữ nhưng không trong cuộc gọi nào", senderId);
        }
    }

    /**
     * ⭐ NEW: Handle binary messages (video frames)
     */
    @Override
    public void onMessage(WebSocket conn, ByteBuffer message) {
        Integer senderId = getUserIdFromConnection(conn);
        if (senderId == null) {
            LoggerUtil.warn("⚠️ Received video frame from unregistered connection");
            return;
        }

        // Find active call for this user
        CallSession call = findCallByUser(senderId);
        if (call == null) {
            LoggerUtil.warn("⚠️ User {} not in any active call", senderId);
            return;
        }

        // Get the other participant
        int receiverId = call.getOtherUser(senderId);
        WebSocket receiverConn = userConnections.get(receiverId);

        if (receiverConn != null && receiverConn.isOpen()) {
            // ⭐ Relay video frame to the other participant
            receiverConn.send(message);
            LoggerUtil.debug("📡 Relayed frame: {} -> {} ({} bytes)",
                    senderId, receiverId, message.remaining());
        }
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        LoggerUtil.error("WebSocket error", ex);
    }

    @Override
    public void onStart() {
        LoggerUtil.info("WebSocket server started successfully on port {}", this.port);
        setConnectionLostTimeout(100);
    }

    /**
     * Register user connection for chat
     */
    private void handleRegister(WebSocket conn, Map<String, Object> data) {
        try {
            int userId = ((Double) data.get("userId")).intValue();
            userConnections.put(userId, conn);
            conn.setAttachment(userId); // Store userId in connection

            // Send confirmation
            Map<String, Object> response = new HashMap<>();
            response.put("type", "registered");
            response.put("userId", userId);
            conn.send(gson.toJson(response));

            LoggerUtil.info("✓ User {} registered to WebSocket", userId);

        } catch (Exception e) {
            LoggerUtil.error("Error registering user", e);
        }
    }

    /**
     * ⭐ NEW: Register user for video call
     */
    private void handleVideoRegister(WebSocket conn, Map<String, Object> data) {
        try {
            int userId = ((Double) data.get("userId")).intValue();
            int callId = ((Double) data.get("callId")).intValue();
            int otherUserId = ((Double) data.get("otherUserId")).intValue();

            conn.setAttachment(userId);
            userConnections.put(userId, conn);

            CallSession existing = activeCalls.get(callId);
            if (existing == null) {
                activeCalls.put(callId, new CallSession(callId, userId, otherUserId));
                LoggerUtil.info("✓ Call {} registered - first participant: {}", callId, userId);
            } else {
                LoggerUtil.info("✓ Call {} - both participants ready", callId);
            }

            Map<String, Object> response = new HashMap<>();
            response.put("type", "video_registered");
            response.put("callId", callId);
            response.put("userId", userId);
            conn.send(gson.toJson(response));

            LoggerUtil.info("✅ Video registration complete for user {}", userId);

        } catch (Exception e) {
            LoggerUtil.error("Error registering video call", e);
        }
    }

    /**
     * Handle ping to keep connection alive
     */
    private void handlePing(WebSocket conn) {
        Map<String, Object> response = new HashMap<>();
        response.put("type", "pong");
        conn.send(gson.toJson(response));
    }

    // ===== STATIC METHODS FOR EXTERNAL USE =====

    /**
     * ⭐ Send message to a specific user (STATIC)
     * Used by FileServiceImpl and other services
     */
    public static void sendToUser(int userId, Map<String, Object> message) {
        WebSocket connection = userConnections.get(userId);


        if (connection != null && connection.isOpen()) {
            try {
                String json = new Gson().toJson(message);
                connection.send(json);
                LoggerUtil.info("✓ Sent {} notification to user {}", message.get("type"), userId);
            } catch (Exception e) {
                LoggerUtil.error("Failed to send to user " + userId, e);
            }
        } else {
            LoggerUtil.warn("⚠ User {} not connected to WebSocket", userId);
        }
    }



    /**
     * ⭐ Send message to all members of a group (STATIC)
     * Used by FileServiceImpl for group file uploads
     */
    public static void sendToGroup(int groupId, Map<String, Object> message) {
        try {
            Connection conn = org.example.danbainoso.database.DatabaseConnection.getConnection();
            String sql = "SELECT user_id FROM group_members WHERE group_id = ?";

            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, groupId);
                ResultSet rs = pstmt.executeQuery();

                int sentCount = 0;
                while (rs.next()) {
                    int userId = rs.getInt("user_id");
                    WebSocket connection = userConnections.get(userId);

                    if (connection != null && connection.isOpen()) {
                        try {
                            String json = new Gson().toJson(message);
                            connection.send(json);
                            sentCount++;
                        } catch (Exception e) {
                            LoggerUtil.error("Failed to send to user " + userId, e);
                        }
                    }
                }

                LoggerUtil.info("✓ Sent {} notification to group {} ({} members)",
                        message.get("type"), groupId, sentCount);
            }

        } catch (Exception e) {
            LoggerUtil.error("Failed to send to group " + groupId, e);
        }
    }

    // ===== INSTANCE METHODS =====

    /**
     * Push new message notification to user
     */
    public void pushNewMessage(int userId, int senderId, String senderName, String preview) {
        WebSocket conn = userConnections.get(userId);
        if (conn != null && conn.isOpen()) {
            Map<String, Object> notification = new HashMap<>();
            notification.put("type", "new_message");
            notification.put("senderId", senderId);
            notification.put("senderName", senderName);
            notification.put("preview", preview);
            notification.put("timestamp", System.currentTimeMillis());

            conn.send(gson.toJson(notification));
            LoggerUtil.info("Pushed message notification to user {}", userId);
        }
    }

    /**
     * Push incoming call notification
     */
    public void pushIncomingCall(int userId, int callerId, String callerName, int callId) {
        WebSocket conn = userConnections.get(userId);
        if (conn != null && conn.isOpen()) {
            Map<String, Object> notification = new HashMap<>();
            notification.put("type", "incoming_call");
            notification.put("callerId", callerId);
            notification.put("callerName", callerName);
            notification.put("callId", callId);

            conn.send(gson.toJson(notification));
            LoggerUtil.info("✓ Pushed call notification to user {}", userId);
        } else {
            LoggerUtil.warn("⚠️ User {} not connected to WebSocket", userId);
        }
    }

    /**
     * Push user status change (online/offline)
     */
    public void pushUserStatus(int userId, String status) {
        Map<String, Object> notification = new HashMap<>();
        notification.put("type", "user_status");
        notification.put("userId", userId);
        notification.put("status", status);

        String message = gson.toJson(notification);
        broadcast(message);

        LoggerUtil.info("Broadcasted user {} status: {}", userId, status);
    }

    /**
     * Push group message notification
     */
    public void pushGroupMessage(int groupId, int senderId, String senderName, String preview) {
        Map<String, Object> notification = new HashMap<>();
        notification.put("type", "group_message");
        notification.put("groupId", groupId);
        notification.put("senderId", senderId);
        notification.put("senderName", senderName);
        notification.put("preview", preview);

        String message = gson.toJson(notification);
        broadcast(message);
    }

    /**
     * Send a custom notification to a specific user
     */
    public void sendNotificationToUser(int userId, Map<String, Object> notification) {
        WebSocket conn = userConnections.get(userId);
        if (conn != null && conn.isOpen()) {
            String message = gson.toJson(notification);
            conn.send(message);
            LoggerUtil.debug("Sent notification to user {}: {}", userId, notification.get("type"));
        }
    }

    /**
     * Push typing indicator notification
     */
    public void pushTypingIndicator(int receiverId, int senderId, String senderName) {
        WebSocket conn = userConnections.get(receiverId);
        if (conn != null && conn.isOpen()) {
            Map<String, Object> notification = new HashMap<>();
            notification.put("type", "typing");
            notification.put("senderId", senderId);
            notification.put("senderName", senderName);
            notification.put("timestamp", System.currentTimeMillis());

            conn.send(gson.toJson(notification));
            LoggerUtil.debug("Pushed typing indicator to user {} from {}", receiverId, senderName);
        }
    }

    /**
     * Push reaction update notification
     */
    public void pushReactionUpdate(int userId, int messageId) {
        WebSocket conn = userConnections.get(userId);
        if (conn != null && conn.isOpen()) {
            Map<String, Object> notification = new HashMap<>();
            notification.put("type", "reaction");
            notification.put("messageId", messageId);
            notification.put("timestamp", System.currentTimeMillis());

            conn.send(gson.toJson(notification));
            LoggerUtil.debug("Pushed reaction update to user {} for message {}", userId, messageId);
        }
    }

    // ===== HELPER METHODS =====

    /**
     * Find call session by user ID
     */
    private CallSession findCallByUser(int userId) {
        return activeCalls.values().stream()
                .filter(call -> call.hasUser(userId))
                .findFirst()
                .orElse(null);
    }

    /**
     * Get user ID from connection attachment
     */
    private Integer getUserIdFromConnection(WebSocket conn) {
        Object attachment = conn.getAttachment();
        if (attachment instanceof Integer) {
            return (Integer) attachment;
        }
        return null;
    }

    /**
     * Check if user is connected
     */
    public boolean isUserConnected(int userId) {
        WebSocket conn = userConnections.get(userId);
        return conn != null && conn.isOpen();
    }

    /**
     * Get number of active connections
     */
    public int getActiveConnections() {
        return userConnections.size();
    }

    /**
     * Get number of active video calls
     */
    public int getActiveCalls() {
        return activeCalls.size();
    }
}