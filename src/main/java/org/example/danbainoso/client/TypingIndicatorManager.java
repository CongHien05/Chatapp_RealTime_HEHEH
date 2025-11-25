package org.example.danbainoso.client;

import javafx.application.Platform;
import javafx.scene.control.Label;
import org.example.danbainoso.utils.LoggerUtil;

import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manager for showing "User is typing..." indicators
 */
public class TypingIndicatorManager {

    private static TypingIndicatorManager instance;
    private final Map<Integer, Timer> typingTimers = new ConcurrentHashMap<>();
    private Label typingLabel;
    private WebSocketClient webSocketClient;
    private int currentUserId;

    private static final int TYPING_TIMEOUT = 3000; // 3 seconds

    private TypingIndicatorManager() {
    }

    public static TypingIndicatorManager getInstance() {
        if (instance == null) {
            instance = new TypingIndicatorManager();
        }
        return instance;
    }

    public void setTypingLabel(Label label) {
        this.typingLabel = label;
    }

    public void setWebSocketClient(WebSocketClient client) {
        this.webSocketClient = client;
    }

    public void setCurrentUserId(int userId) {
        this.currentUserId = userId;
    }

    /**
     * Notify that current user is typing to a specific user
     */
    public void sendTypingIndicator(int receiverId) {
        if (webSocketClient == null || !webSocketClient.isOpen()) {
            return;
        }

        try {
            Map<String, Object> message = new java.util.HashMap<>();
            message.put("type", "typing");
            message.put("senderId", currentUserId);
            message.put("receiverId", receiverId);

            webSocketClient.send(new com.google.gson.Gson().toJson(message));
            LoggerUtil.debug("Sent typing indicator to user {}", receiverId);

        } catch (Exception e) {
            LoggerUtil.error("Error sending typing indicator", e);
        }
    }

    /**
     * Handle typing indicator from another user
     */
    public void handleTypingIndicator(int senderId, String senderName) {
        // Cancel existing timer
        Timer existingTimer = typingTimers.get(senderId);
        if (existingTimer != null) {
            existingTimer.cancel();
        }

        // Show "User is typing..."
        Platform.runLater(() -> {
            if (typingLabel != null) {
                typingLabel.setText(senderName + " is typing...");
                typingLabel.setVisible(true);
            }
        });

        // Auto-hide after timeout
        Timer timer = new Timer(true);
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> {
                    if (typingLabel != null) {
                        typingLabel.setVisible(false);
                    }
                });
                typingTimers.remove(senderId);
            }
        }, TYPING_TIMEOUT);

        typingTimers.put(senderId, timer);
    }

    /**
     * Clear typing indicator for a user
     */
    public void clearTypingIndicator(int userId) {
        Timer timer = typingTimers.remove(userId);
        if (timer != null) {
            timer.cancel();
        }

        Platform.runLater(() -> {
            if (typingLabel != null) {
                typingLabel.setVisible(false);
            }
        });
    }

    /**
     * Clear all typing indicators
     */
    public void clearAll() {
        typingTimers.values().forEach(Timer::cancel);
        typingTimers.clear();

        Platform.runLater(() -> {
            if (typingLabel != null) {
                typingLabel.setVisible(false);
            }
        });
    }
}