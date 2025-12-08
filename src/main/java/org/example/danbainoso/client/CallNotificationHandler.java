package org.example.danbainoso.client;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.example.danbainoso.client.ui.VideoCallController;
import org.example.danbainoso.shared.VideoService;
import org.example.danbainoso.shared.models.CallRequest;
import org.example.danbainoso.shared.models.User;
import org.example.danbainoso.utils.LoggerUtil;
import org.example.danbainoso.utils.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;



/**
 * Handles incoming call notifications via WebSocket
 */
public class CallNotificationHandler {

    private VideoService videoService;
    private ClientRMI clientRMI;
    private NotificationManager notificationManager;



    public CallNotificationHandler() {

        this.clientRMI = ClientRMI.getInstance();
        this.notificationManager = NotificationManager.getInstance();

        try {
            Registry registry = LocateRegistry.getRegistry(Config.getClientServerHost(), Config.getRmiPort());
            videoService = (VideoService) registry.lookup("VideoService");
        } catch (Exception e) {
            LoggerUtil.error("Failed to connect to VideoService", e);
        }
    }

    /**
     * Handle incoming call notification from WebSocket
     */
    public void handleIncomingCall(int callerId, String callerName, int callId) {
        LoggerUtil.info("Incoming call from {} (callId: {})", callerName, callId);

        // Show notification with accept/reject buttons
        notificationManager.showIncomingCallNotification(
                callerName,
                callId,
                accepted -> {
                    if (accepted) {
                        acceptCall(callerId, callerName, callId);
                    } else {
                        rejectCall(callId);
                    }
                }
        );
    }

    /**
     * Accept incoming call
     */
    private void acceptCall(int callerId, String callerName, int callId) {
        LoggerUtil.info("Accepting call from {} with callId: {}", callerName, callId);

        Platform.runLater(() -> {
            try {
                // Get caller info
                User caller = clientRMI.getUserByUsername(callerName);
                if (caller == null) {
                    caller = new User();
                    caller.setUserId(callerId);
                    caller.setFullName(callerName);
                }

                // Open video call window với callId
                openVideoCallWindow(caller, true, callId);

            } catch (Exception e) {
                LoggerUtil.error("Error accepting call", e);
                notificationManager.showSystemNotification(
                        "Error",
                        "Failed to accept call: " + e.getMessage(),
                        NotificationManager.NotificationType.ERROR
                );
            }
        });
    }

    /**
     * Reject incoming call
     */
    private void rejectCall(int callId) {
        LoggerUtil.info("Rejecting call {}", callId);

        new Thread(() -> {
            try {
                boolean success = videoService.rejectCall(callId);
                if (success) {
                    LoggerUtil.info("Call {} rejected successfully", callId);
                }
            } catch (Exception e) {
                LoggerUtil.error("Error rejecting call", e);
            }
        }).start();
    }

    /**
     * Open video call window
     */
    private void openVideoCallWindow(User remoteUser, boolean isIncoming, int callId) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/org/example/danbainoso/client/ui/videocall.fxml")
            );
            Parent root = loader.load();

            VideoCallController controller = loader.getController();
            controller.initCall(remoteUser, isIncoming);

            if (callId > 0) {
                controller.setCallId(callId);
            }

            Stage callStage = new Stage();
            callStage.setTitle("Video Call - " + remoteUser.getFullName());
            callStage.setScene(new Scene(root, 800, 600));
            callStage.show();

            LoggerUtil.info("Video call window opened for {}", remoteUser.getFullName());

        } catch (Exception e) {
            LoggerUtil.error("Error opening video call window", e);
            notificationManager.showSystemNotification(
                    "Error",
                    "Failed to open video call window",
                    NotificationManager.NotificationType.ERROR
            );
        }
    }
}