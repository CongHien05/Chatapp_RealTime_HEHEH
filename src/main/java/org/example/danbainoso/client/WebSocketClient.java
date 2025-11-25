package org.example.danbainoso.client;

import com.google.gson.Gson;
import javafx.application.Platform;
import org.example.danbainoso.utils.LoggerUtil;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * WebSocket client for receiving real-time notifications AND video streaming
 */
public class WebSocketClient extends org.java_websocket.client.WebSocketClient {

    private final Gson gson = new Gson();
    private Consumer<Map<String, Object>> messageHandler;
    private Consumer<byte[]> videoFrameHandler; // ⭐ NEW
    private boolean isRegistered = false;

    public WebSocketClient(String serverUri) throws Exception {
        super(new URI(serverUri));
        LoggerUtil.info("WebSocket client initialized");
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        LoggerUtil.info("✓ WebSocket connection opened");
    }

    @Override
    public void onMessage(String message) {
        try {
            Map<String, Object> data = gson.fromJson(message, Map.class);
            String type = (String) data.get("type");

            switch (type) {
                case "registered":
                    isRegistered = true;
                    LoggerUtil.info("✓ Successfully registered to WebSocket server");
                    break;

                case "video_registered": // ⭐ NEW
                    int callId = ((Double) data.get("callId")).intValue();
                    LoggerUtil.info("✓ Video call {} registered", callId);
                    break;

                case "new_message":
                    handleNewMessage(data);
                    break;

                case "incoming_call":
                    handleIncomingCall(data);
                    break;

                case "user_status":
                    handleUserStatus(data);
                    break;

                case "group_message":
                    handleGroupMessage(data);
                    break;

                case "pong":
                    // Ping response
                    break;

                default:
                    LoggerUtil.warn("Unknown notification type: {}", type);
            }

            // Forward to message handler
            if (messageHandler != null) {
                Platform.runLater(() -> messageHandler.accept(data));
            }

        } catch (Exception e) {
            LoggerUtil.error("Error processing WebSocket message", e);
        }
    }

    /**
     * ⭐ NEW: Handle binary messages (video frames)
     */
    @Override
    public void onMessage(ByteBuffer bytes) {
        if (videoFrameHandler != null) {
            byte[] frameData = new byte[bytes.remaining()];
            bytes.get(frameData);

            LoggerUtil.debug("📥 Received video frame: {} bytes", frameData.length);

            // Process in JavaFX thread
            Platform.runLater(() -> videoFrameHandler.accept(frameData));
        } else {
            LoggerUtil.warn("⚠️ Received video frame but no handler set!");
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        isRegistered = false;
        LoggerUtil.info("WebSocket connection closed: {}", reason);
    }

    @Override
    public void onError(Exception ex) {
        LoggerUtil.error("WebSocket error", ex);
    }

    /**
     * Register user with WebSocket server for chat
     */
    public void register(int userId) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "register");
        message.put("userId", userId);

        send(gson.toJson(message));
        LoggerUtil.info("Sent registration request for user {}", userId);
    }

    /**
     * ⭐ NEW: Register for video call
     */
    public void registerForVideoCall(int userId, int callId, int otherUserId) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", "video_register");
        message.put("userId", userId);
        message.put("callId", callId);
        message.put("otherUserId", otherUserId);

        send(gson.toJson(message));
        LoggerUtil.info("✓ Sent video registration for call {} (user {} with {})",
                callId, userId, otherUserId);
    }

    /**
     * ⭐ NEW: Send video frame
     */
    public void sendVideoFrame(byte[] frameData) {
        if (isOpen()) {
            send(frameData);
            LoggerUtil.debug("📤 Sent video frame: {} bytes", frameData.length);
        } else {
            LoggerUtil.warn("⚠️ Cannot send frame - WebSocket not open!");
        }
    }

    /**
     * Send ping to keep connection alive
     */
    public void sendPing() {
        if (isOpen()) {
            Map<String, Object> message = new HashMap<>();
            message.put("type", "ping");
            send(gson.toJson(message));
        }
    }

    /**
     * Set message handler for text notifications
     */
    public void setMessageHandler(Consumer<Map<String, Object>> handler) {
        this.messageHandler = handler;
    }

    /**
     * ⭐ NEW: Set video frame handler
     */
    public void setVideoFrameHandler(Consumer<byte[]> handler) {
        this.videoFrameHandler = handler;
    }

    /**
     * Check if registered
     */
    public boolean isRegistered() {
        return isRegistered && isOpen();
    }

    private void handleNewMessage(Map<String, Object> data) {
        int senderId = ((Double) data.get("senderId")).intValue();
        String senderName = (String) data.get("senderName");
        String preview = (String) data.get("preview");

        LoggerUtil.info("New message from {}: {}", senderName, preview);
    }

    private void handleIncomingCall(Map<String, Object> data) {
        int callerId = ((Double) data.get("callerId")).intValue();
        String callerName = (String) data.get("callerName");
        int callId = ((Double) data.get("callId")).intValue();

        LoggerUtil.info("Incoming call from {}", callerName);
    }

    private void handleUserStatus(Map<String, Object> data) {
        int userId = ((Double) data.get("userId")).intValue();
        String status = (String) data.get("status");

        LoggerUtil.info("User {} is now {}", userId, status);
    }

    private void handleGroupMessage(Map<String, Object> data) {
        int groupId = ((Double) data.get("groupId")).intValue();
        int senderId = ((Double) data.get("senderId")).intValue();
        String senderName = (String) data.get("senderName");
        String preview = (String) data.get("preview");

        LoggerUtil.info("New group message in group {} from {}", groupId, senderName);
    }
}