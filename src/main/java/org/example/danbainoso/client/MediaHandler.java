package org.example.danbainoso.client;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import org.example.danbainoso.ai.SignLanguageOverlay;
import org.example.danbainoso.utils.LoggerUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

// ⭐ IMPORT WEBCAM CAPTURE
import com.github.sarxos.webcam.Webcam;
import com.github.sarxos.webcam.WebcamResolution;

/**
 * MediaHandler with REAL webcam capture using existing WebSocketClient
 */
public class MediaHandler {

    private boolean isCapturing = false;
    private boolean isStreaming = false;

    private ImageView localVideoView;
    private ImageView remoteVideoView;

    private Thread captureThread;
    private static Webcam webcam; // ⭐ Static to reuse same instance
    private WebSocketClient webSocketClient; // ⭐ Use existing WebSocketClient

    private SignLanguageOverlay signLanguageOverlay;

    public MediaHandler() {
        LoggerUtil.info("MediaHandler initialized");
    }

    /**
     * ⭐ Set WebSocket client for streaming (reuse existing client)
     */

    public void setSignLanguageOverlay(SignLanguageOverlay overlay) {
        this.signLanguageOverlay = overlay;
        LoggerUtil.info("✓ SignLanguageOverlay connected to MediaHandler");
    }


    public void setWebSocketClient(WebSocketClient client) {
        this.webSocketClient = client;

        // Set callback to receive remote frames
        if (client != null) {
            client.setVideoFrameHandler(this::displayRemoteFrame);
            LoggerUtil.info("✓ WebSocket client set in MediaHandler");
        }
    }

    public void setLocalVideoView(ImageView videoView) {
        this.localVideoView = videoView;
    }

    public void setRemoteVideoView(ImageView videoView) {
        this.remoteVideoView = videoView;
    }

    /**
     * Start capturing REAL video from webcam
     */
    public boolean startCapture() {
        if (isCapturing) {
            LoggerUtil.warn("Already capturing");


            return false;
        }

        try {
            // ⭐ Initialize webcam once (singleton pattern)
            if (webcam == null) {
                webcam = Webcam.getDefault();
                if (webcam == null) {
                    LoggerUtil.error("❌ No webcam found!");
                    return false;
                }
                LoggerUtil.info("Webcam instance created: {}", webcam.getName());
            }

            // ⭐ Handle already-open webcam
            if (webcam.isOpen()) {
                LoggerUtil.warn("Webcam already open, reusing connection");
                isCapturing = true;

                // Start capture thread
                captureThread = new Thread(this::captureLoop);
                captureThread.setDaemon(true);
                captureThread.start();

                LoggerUtil.info("✓ Video capture started (reused connection)");
                return true;
            }

            // ⭐ Try to unlock if locked
            if (webcam.getLock().isLocked()) {
                LoggerUtil.warn("Webcam is locked, attempting to unlock...");
                try {
                    webcam.getLock().unlock();
                    Thread.sleep(500);
                } catch (Exception e) {
                    LoggerUtil.error("Failed to unlock webcam", e);
                }
            }

            // Set resolution before opening
            try {
                webcam.setViewSize(WebcamResolution.VGA.getSize()); // 640x480
            } catch (IllegalStateException e) {
                LoggerUtil.warn("Could not set resolution (webcam may be in use): {}", e.getMessage());
            }

            // Open webcam
            webcam.open();
            LoggerUtil.info("✓ Webcam opened: {}", webcam.getName());

            isCapturing = true;

            // Start capture thread
            captureThread = new Thread(this::captureLoop);
            captureThread.setDaemon(true);
            captureThread.start();

            LoggerUtil.info("✓ Video capture started");
            return true;

        } catch (Exception e) {
            LoggerUtil.error("Failed to start video capture", e);
            isCapturing = false;

            // Try to recover
            if (webcam != null && webcam.isOpen()) {
                try {
                    webcam.close();
                    webcam = null; // Reset for next attempt
                } catch (Exception ex) {
                    LoggerUtil.error("Error closing webcam", ex);
                }
            }

            return false;
        }
    }

    /**
     * Stop capturing video
     */
    public void stopCapture() {
        isCapturing = false;

        if (captureThread != null) {
            captureThread.interrupt();
            captureThread = null;
        }

        // ⭐ DON'T close webcam - keep it open for reuse
        LoggerUtil.info("Video capture stopped (webcam kept open for reuse)");
    }

    /**
     * Start streaming video to remote peer
     */
    public boolean startStreaming() {
        if (!isCapturing) {
            LoggerUtil.error("❌ Cannot stream: not capturing");
            return false;
        }

        if (webSocketClient == null) {
            LoggerUtil.error("❌ Cannot stream: WebSocket client is null");
            return false;
        }

        if (!webSocketClient.isOpen()) {
            LoggerUtil.error("❌ Cannot stream: WebSocket not connected");
            return false;
        }

        isStreaming = true;
        LoggerUtil.info("✅ Video streaming STARTED - isCapturing: {}, wsOpen: {}",
                isCapturing, webSocketClient.isOpen());
        return true;
    }

    /**
     * Stop streaming video
     */
    public void stopStreaming() {
        isStreaming = false;
        LoggerUtil.info("Video streaming stopped");
    }

    /**
     * ⭐ Capture loop with REAL webcam
     */
    private void captureLoop() {
        int frameCount = 0;
        int sentFrames = 0;
        long lastLogTime = System.currentTimeMillis();

        while (isCapturing && webcam != null && webcam.isOpen()) {
            try {
                // ⭐ Get frame from REAL webcam
                BufferedImage frame = webcam.getImage();

                if (frame == null) {
                    LoggerUtil.warn("Null frame from webcam");
                    Thread.sleep(100);
                    continue;
                }

                // ⭐⭐⭐ THÊM 2 DÒNG NÀY - Gửi frame cho AI ⭐⭐⭐
                if (signLanguageOverlay != null) {
                    signLanguageOverlay.updateFrame(frame);
                }
                // ⭐⭐⭐ HẾT PHẦN THÊM ⭐⭐⭐

                // Display on local view
                if (localVideoView != null) {
                    javafx.application.Platform.runLater(() -> {
                        Image image = convertToFxImage(frame);
                        localVideoView.setImage(image);
                    });
                }

                // ⭐ If streaming, send to remote via WebSocket
                if (isStreaming && webSocketClient != null && webSocketClient.isOpen()) {
                    try {
                        byte[] frameData = encodeFrame(frame);
                        webSocketClient.sendVideoFrame(frameData);
                        sentFrames++;
                    } catch (Exception e) {
                        LoggerUtil.error("Error sending frame", e);
                    }
                }

                frameCount++;

                // Log every 5 seconds
                long now = System.currentTimeMillis();
                if (now - lastLogTime > 5000) {
                    LoggerUtil.info("📹 Captured: {} frames | Sent: {} frames | Streaming: {}",
                            frameCount, sentFrames, isStreaming);
                    lastLogTime = now;
                    frameCount = 0;
                    sentFrames = 0;
                }

                Thread.sleep(33); // ~30 FPS



            } catch (InterruptedException e) {
                break;
            } catch (Exception e) {
                LoggerUtil.error("Error in capture loop", e);
            }
        }

        LoggerUtil.info("Capture loop ended");
    }


    /**
     * ⭐ Display remote video frame received via WebSocket
     */
    public void displayRemoteFrame(byte[] frameData) {
        try {
            BufferedImage frame = decodeFrame(frameData);

            if (remoteVideoView != null && frame != null) {
                javafx.application.Platform.runLater(() -> {
                    Image image = convertToFxImage(frame);
                    remoteVideoView.setImage(image);
                });
            }

        } catch (Exception e) {
            LoggerUtil.error("Error displaying remote frame", e);
        }
    }

    /**
     * Convert BufferedImage to JavaFX Image
     */
    private Image convertToFxImage(BufferedImage bufferedImage) {
        WritableImage image = new WritableImage(
                bufferedImage.getWidth(),
                bufferedImage.getHeight()
        );
        PixelWriter pw = image.getPixelWriter();

        for (int x = 0; x < bufferedImage.getWidth(); x++) {
            for (int y = 0; y < bufferedImage.getHeight(); y++) {
                pw.setArgb(x, y, bufferedImage.getRGB(x, y));
            }
        }

        return image;
    }

    /**
     * Encode frame to JPEG byte array
     */
    private byte[] encodeFrame(BufferedImage frame) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(frame, "jpg", baos);
        return baos.toByteArray();
    }

    /**
     * Decode frame from byte array
     */
    private BufferedImage decodeFrame(byte[] frameData) throws IOException {
        ByteArrayInputStream bais = new ByteArrayInputStream(frameData);
        return ImageIO.read(bais);
    }

    public boolean isCapturing() {
        return isCapturing;
    }

    public boolean isStreaming() {
        return isStreaming;
    }

    /**
     * Cleanup resources
     */
    public void cleanup() {
        stopStreaming();
        stopCapture();

        // ⭐ Only close webcam on final cleanup
        if (webcam != null && webcam.isOpen()) {
            try {
                webcam.close();
                LoggerUtil.info("Webcam closed");
            } catch (Exception e) {
                LoggerUtil.error("Error closing webcam", e);
            }
        }

        LoggerUtil.info("MediaHandler cleaned up");
    }

    /**
     * ⭐ Force release webcam (for emergency cleanup)
     */
    public static void forceReleaseWebcam() {
        if (webcam != null) {
            try {
                if (webcam.isOpen()) {
                    webcam.close();
                }
                if (webcam.getLock().isLocked()) {
                    webcam.getLock().unlock();
                }
                webcam = null;
                LoggerUtil.info("✓ Webcam force released");
            } catch (Exception e) {
                LoggerUtil.error("Error force releasing webcam", e);
            }
        }
    }
}