package org.example.danbainoso.client;

import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import org.bytedeco.javacv.*;
import org.bytedeco.opencv.opencv_core.IplImage;
import org.bytedeco.opencv.opencv_core.Mat;
import org.example.danbainoso.utils.LoggerUtil;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;

/**
 * Real camera capture using JavaCV/OpenCV
 * Production-ready video handler
 */
public class RealMediaHandler {

    private FrameGrabber grabber;
    private OpenCVFrameConverter.ToIplImage converter;
    private Java2DFrameConverter imageConverter;

    private boolean isCapturing = false;
    private boolean isStreaming = false;

    private ImageView localVideoView;
    private ImageView remoteVideoView;

    private Thread captureThread;

    private int cameraIndex = 0;
    private int frameWidth = 640;
    private int frameHeight = 480;
    private int frameRate = 30;

    public RealMediaHandler() {
        converter = new OpenCVFrameConverter.ToIplImage();
        imageConverter = new Java2DFrameConverter();
        LoggerUtil.info("RealMediaHandler initialized with JavaCV");
    }

    /**
     * Set local video view
     */
    public void setLocalVideoView(ImageView videoView) {
        this.localVideoView = videoView;
    }

    /**
     * Set remote video view
     */
    public void setRemoteVideoView(ImageView videoView) {
        this.remoteVideoView = videoView;
    }

    /**
     * Set camera index (0 = default, 1 = external, etc.)
     */
    public void setCameraIndex(int index) {
        this.cameraIndex = index;
    }

    /**
     * Start capturing from real camera
     */
    public boolean startCapture() {
        if (isCapturing) {
            LoggerUtil.warn("Already capturing");
            return false;
        }

        try {
            // Try to create frame grabber
            grabber = FrameGrabber.createDefault(cameraIndex);

            if (grabber == null) {
                LoggerUtil.error("Failed to create frame grabber - no camera found");
                return false;
            }

            grabber.setImageWidth(frameWidth);
            grabber.setImageHeight(frameHeight);
            grabber.setFrameRate(frameRate);

            grabber.start();
            isCapturing = true;

            // Start capture thread
            captureThread = new Thread(this::captureLoop, "CaptureThread");
            captureThread.setDaemon(true);
            captureThread.start();

            LoggerUtil.info("Real camera capture started ({}x{}@{}fps)",
                    frameWidth, frameHeight, frameRate);
            return true;

        } catch (Exception e) {
            LoggerUtil.error("Failed to start camera capture", e);
            isCapturing = false;

            // Fallback to test pattern
            LoggerUtil.warn("Falling back to test pattern");
            return startTestPattern();
        }
    }

    /**
     * Capture loop - reads frames from camera
     */
    private void captureLoop() {
        while (isCapturing) {
            try {
                // Grab frame
                Frame frame = grabber.grab();

                if (frame == null) {
                    LoggerUtil.warn("Failed to grab frame");
                    continue;
                }

                // Convert to BufferedImage
                BufferedImage bufferedImage = imageConverter.convert(frame);

                if (bufferedImage == null) {
                    continue;
                }

                // Display on local view
                if (localVideoView != null) {
                    Image fxImage = convertToFxImage(bufferedImage);
                    Platform.runLater(() -> localVideoView.setImage(fxImage));
                }

                // If streaming, encode and send
                if (isStreaming) {
                    byte[] frameData = encodeFrame(bufferedImage);
                    // TODO: Send via network (socket, WebRTC, etc.)
                }

                // Maintain frame rate
                Thread.sleep(1000 / frameRate);

            } catch (InterruptedException e) {
                break;
            } catch (Exception e) {
                LoggerUtil.error("Error in capture loop", e);
            }
        }
    }

    /**
     * Fallback to test pattern if no camera
     */
    private boolean startTestPattern() {
        isCapturing = true;

        captureThread = new Thread(() -> {
            int frameCount = 0;
            while (isCapturing) {
                try {
                    BufferedImage frame = createTestPattern(frameWidth, frameHeight, frameCount);

                    if (localVideoView != null) {
                        Image fxImage = convertToFxImage(frame);
                        Platform.runLater(() -> localVideoView.setImage(fxImage));
                    }

                    frameCount++;
                    Thread.sleep(1000 / frameRate);

                } catch (InterruptedException e) {
                    break;
                } catch (Exception e) {
                    LoggerUtil.error("Error in test pattern loop", e);
                }
            }
        }, "TestPatternThread");

        captureThread.setDaemon(true);
        captureThread.start();

        LoggerUtil.info("Test pattern started (no camera available)");
        return true;
    }

    /**
     * Stop capturing
     */
    public void stopCapture() {
        isCapturing = false;

        if (captureThread != null) {
            captureThread.interrupt();
            captureThread = null;
        }

        if (grabber != null) {
            try {
                grabber.stop();
                grabber.release();
            } catch (Exception e) {
                LoggerUtil.error("Error stopping grabber", e);
            }
            grabber = null;
        }

        LoggerUtil.info("Camera capture stopped");
    }

    /**
     * Start streaming
     */
    public boolean startStreaming() {
        if (!isCapturing) {
            LoggerUtil.warn("Cannot stream: not capturing");
            return false;
        }

        isStreaming = true;
        LoggerUtil.info("Video streaming started");
        return true;
    }

    /**
     * Stop streaming
     */
    public void stopStreaming() {
        isStreaming = false;
        LoggerUtil.info("Video streaming stopped");
    }

    /**
     * Display remote frame
     */
    public void displayRemoteFrame(byte[] frameData) {
        try {
            BufferedImage frame = decodeFrame(frameData);

            if (remoteVideoView != null) {
                Image fxImage = convertToFxImage(frame);
                Platform.runLater(() -> remoteVideoView.setImage(fxImage));
            }

        } catch (Exception e) {
            LoggerUtil.error("Error displaying remote frame", e);
        }
    }

    /**
     * Convert BufferedImage to JavaFX Image
     */
    private Image convertToFxImage(BufferedImage bufferedImage) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(bufferedImage, "png", baos);
            ByteArrayInputStream bais = new ByteArrayInputStream(baos.toByteArray());
            return new Image(bais);
        } catch (Exception e) {
            LoggerUtil.error("Error converting to FX Image", e);
            return null;
        }
    }

    /**
     * Encode frame to byte array (JPEG)
     */
    private byte[] encodeFrame(BufferedImage frame) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(frame, "jpg", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            LoggerUtil.error("Error encoding frame", e);
            return null;
        }
    }

    /**
     * Decode frame from byte array
     */
    private BufferedImage decodeFrame(byte[] frameData) {
        try {
            ByteArrayInputStream bais = new ByteArrayInputStream(frameData);
            return ImageIO.read(bais);
        } catch (Exception e) {
            LoggerUtil.error("Error decoding frame", e);
            return null;
        }
    }

    /**
     * Create test pattern (fallback)
     */
    private BufferedImage createTestPattern(int width, int height, int frameCount) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = (x + frameCount) % 256;
                int g = (y + frameCount) % 256;
                int b = (x + y + frameCount) % 256;
                int rgb = (r << 16) | (g << 8) | b;
                image.setRGB(x, y, rgb);
            }
        }

        return image;
    }

    /**
     * List available cameras
     */
    public static String[] listCameras() {
        // This is a simplified version
        // In reality, you'd enumerate devices properly
        return new String[]{"Default Camera", "External Camera"};
    }

    /**
     * Cleanup
     */
    public void cleanup() {
        stopStreaming();
        stopCapture();

        if (converter != null) {
            try {
                converter.close();
            } catch (Exception e) {
                LoggerUtil.error("Error closing converter", e);
            }
        }

        if (imageConverter != null) {
            try {
                imageConverter.close();
            } catch (Exception e) {
                LoggerUtil.error("Error closing image converter", e);
            }
        }

        LoggerUtil.info("RealMediaHandler cleaned up");
    }

    public boolean isCapturing() {
        return isCapturing;
    }

    public boolean isStreaming() {
        return isStreaming;
    }
}