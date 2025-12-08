package org.example.danbainoso.ai;

import javafx.application.Platform;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import org.example.danbainoso.client.WebSocketClient;
import org.example.danbainoso.utils.Config;
import org.example.danbainoso.utils.LoggerUtil;
import org.json.JSONObject;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class SignLanguageOverlay {

    private final Label displayLabel;

    // UI Menu
    private StackPane menuLayout;
    private TextArea menuContentArea;

    // UI Vẽ (Air Canvas)
    private Canvas drawingCanvas;
    private GraphicsContext gc;
    private boolean isDrawingMode = false;

    // ⭐ THÊM: Lưu vị trí trước đó để vẽ mượt hơn
    private double lastDrawX = -1;
    private double lastDrawY = -1;
    private long lastDrawTime = 0;

    // ⭐ THÊM: Giảm tần suất gửi WebSocket để tránh lag
    private long lastWebSocketSendTime = 0;
    private static final long WEBSOCKET_SEND_INTERVAL = 100; // 100ms giữa mỗi lần gửi

    private ImageView sourceImageView;
    private final AtomicBoolean isActive = new AtomicBoolean(false);
    private ScheduledExecutorService scheduler;
    private final HttpClient httpClient;
    private boolean cameraReady = false;
    private WebSocketClient webSocketClient;
    private BufferedImage currentFrame;

    // --- LOGIC TRẠNG THÁI ---
    private boolean isMenuOpen = false;
    private StringBuilder chatHistory = new StringBuilder();

    // --- LOGIC GHÉP CÂU ---
    private StringBuilder inputBuffer = new StringBuilder();
    private Map<String, String> macroDictionary = new HashMap<>();
    private String lastStablePrediction = "";
    private long lastInputTime = 0;

    private static final String API_URL = "http://" + Config.getClientServerHost() + ":8000/predict";
    private static final int DETECTION_INTERVAL_MS = 300;

    public void setDrawingCanvas(Canvas canvas) {
        this.drawingCanvas = canvas;
        this.gc = canvas.getGraphicsContext2D();

        // ⭐ Cấu hình nét vẽ mượt hơn
        this.gc.setStroke(Color.CYAN);
        this.gc.setLineWidth(3);
        this.gc.setLineCap(javafx.scene.shape.StrokeLineCap.ROUND); // Bo tròn đầu nét vẽ
        this.gc.setLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND); // Bo tròn góc nối
    }

    public SignLanguageOverlay(Label displayLabel) {
        this.displayLabel = displayLabel;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        setupMacros();
    }

    public void setMenuUI(StackPane menuLayout, TextArea menuContentArea) {
        this.menuLayout = menuLayout;
        this.menuContentArea = menuContentArea;
    }

    public void setWebSocketClient(WebSocketClient client) {
        this.webSocketClient = client;
    }

    private void setupMacros() {
        macroDictionary.put("AB", "Xin chào! Bạn khỏe không?");
        macroDictionary.put("OK", "Tôi đồng ý (OK).");
        macroDictionary.put("NO", "Tôi không đồng ý.");
        macroDictionary.put("LOVE", "Thả tim ❤️");
        macroDictionary.put("SOS", "Giúp tôi với!");
    }

    public void setSourceImageView(ImageView imageView) {
        this.sourceImageView = imageView;
    }

    public void initialize() {
        LoggerUtil.info("✓ Sign Language Client initialized (Connected to Python API)");
    }

    public void updateFrame(BufferedImage frame) {
        this.currentFrame = frame;
    }

    public void addToHistory(String text, boolean isMe) {
        String entry = (isMe ? "Tôi: " : "Họ: ") + text + "\n";
        chatHistory.append(entry);

        if (isMenuOpen && menuContentArea != null && menuContentArea.getText().startsWith("lịch sử")) {
            Platform.runLater(() -> menuContentArea.appendText(entry));
        }
    }

    public void startDetection() {
        if (isActive.get()) return;

        isActive.set(true);
        LoggerUtil.info("▶ Starting API detection loop");
        updateDisplay("👁 Detection active...");

        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(this::captureAndSendFrame, 0, DETECTION_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public void stopDetection() {
        if (!isActive.get()) return;

        isActive.set(false);
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
        }

        LoggerUtil.info("⏸ Detection stopped");
        updateDisplay("");
    }

    public boolean isActive() {
        return isActive.get();
    }

    public void setCameraReady(boolean ready) {
        this.cameraReady = ready;
        if (ready) {
            LoggerUtil.info("✅ Camera đã sẵn sàng cho AI");
        } else {
            LoggerUtil.info("⏸ Camera chưa sẵn sàng");
        }
    }

    public List<String> getRecognizableSigns() {
        return Arrays.asList("0-9", "A-Z (ASL)", "Cử chỉ tay");
    }

    private void captureAndSendFrame() {
        if (!isActive.get() || !cameraReady || currentFrame == null) return;
        try {
            int w = currentFrame.getWidth();
            int h = currentFrame.getHeight();
            int cropSize = Math.min(w, h);
            if (cropSize <= 0) return;

            int x = (w - cropSize) / 2;
            int y = (h - cropSize) / 2;

            BufferedImage cropped = currentFrame.getSubimage(x, y, cropSize, cropSize);
            BufferedImage sendImg = new BufferedImage(cropSize, cropSize, BufferedImage.TYPE_3BYTE_BGR);
            Graphics2D g = sendImg.createGraphics();
            g.drawImage(cropped, 0, 0, null);
            g.dispose();

            sendRequestToApi(sendImg);

        } catch (Exception e) {}
    }

    private void processPrediction(String prediction, double confidence, double normX, double normY) {
        if (confidence < 0.5) return;

        // ⭐ CHUẨN HÓA: Gộp POINT và 1 thành "POINT"
        String normalizedPrediction = normalizePredictionLabel(prediction);

        // ⭐ DEBUG LOG (tùy chọn)
        // System.out.printf("🎯 '%s'→'%s' | Conf:%.2f | Menu:%s%n",
        //     prediction, normalizedPrediction, confidence, isMenuOpen?"OPEN":"CLOSE");

        // ========================================
        // CASE 1: XỬ LÝ EMPTY/IDLE
        // ========================================
        if (prediction.equalsIgnoreCase("n") || prediction.trim().isEmpty()) {
            if (System.currentTimeMillis() - lastInputTime > 3000) {
                Platform.runLater(() -> {
                    inputBuffer.setLength(0);
                    lastStablePrediction = "";
                    if (!isMenuOpen) displayLabel.setText("");
                });
            }
            return;
        }

        // ========================================
        // CASE 2: ĐANG MỞ MENU
        // ⭐ POINT trở thành "1" trong menu
        // ========================================
        if (isMenuOpen) {
            // Check stable để tránh spam
            if (normalizedPrediction.equals(lastStablePrediction)) return;
            lastStablePrediction = normalizedPrediction;
            lastInputTime = System.currentTimeMillis();

            // ⭐ LOGIC ĐẶC BIỆT: POINT = Option 1 trong menu
            String menuCommand = normalizedPrediction;
            if (normalizedPrediction.equalsIgnoreCase("POINT")) {
                menuCommand = "1"; // ← Chuyển POINT thành 1
                System.out.println("📌 Menu: POINT → Option 1");
            }

            final String cmd = menuCommand;
            Platform.runLater(() -> handleMenuNavigation(cmd));
            return;
        }

        // ========================================
        // CASE 3: LỆNH MỞ MENU
        // ========================================
        if (normalizedPrediction.equalsIgnoreCase("MENU")) {
            if (normalizedPrediction.equals(lastStablePrediction)) return;
            lastStablePrediction = normalizedPrediction;
            lastInputTime = System.currentTimeMillis();

            Platform.runLater(this::openMenu);
            return;
        }

        // ========================================
        // CASE 4: CHẾ ĐỘ VẼ (NGOÀI MENU)
        // ⭐ POINT = Vẽ khi không có menu
        // ========================================
        boolean isDrawingGesture = normalizedPrediction.equalsIgnoreCase("POINT") ||
                normalizedPrediction.equalsIgnoreCase("FIST") ||
                normalizedPrediction.equalsIgnoreCase("FIVE");

        if (drawingCanvas != null && isDrawingGesture) {
            // ⭐ KHÔNG CHECK STABLE cho vẽ - cho phép vẽ liên tục
            handleDrawingOptimized(normalizedPrediction, normX, normY);
            lastStablePrediction = normalizedPrediction;
            lastInputTime = System.currentTimeMillis();
            return;
        }

        // ========================================
        // CASE 5: GHÉP CHỮ CHAT (các cử chỉ khác)
        // ========================================
        if (normalizedPrediction.equals(lastStablePrediction)) return;
        lastStablePrediction = normalizedPrediction;
        lastInputTime = System.currentTimeMillis();

        Platform.runLater(() -> {
            inputBuffer.append(normalizedPrediction);
            String combo = inputBuffer.toString().toUpperCase();

            if (macroDictionary.containsKey(combo)) {
                String text = macroDictionary.get(combo);
                showText(text, true);
                if (webSocketClient != null) webSocketClient.sendSignLanguageData(text);
                addToHistory(text, true);
                inputBuffer.setLength(0);
                lastStablePrediction = "";
            } else {
                showText("Đang ghép: " + combo, false);
                if (webSocketClient != null) webSocketClient.sendSignLanguageData("Đang ghép: " + combo);
            }
        });
    }

    private String normalizePredictionLabel(String prediction) {
        if (prediction == null || prediction.trim().isEmpty()) {
            return "";
        }

        String normalized = prediction.trim().toUpperCase();

        switch (normalized) {
            case "1":
            case "POINT":
                return "POINT";  // ← Thống nhất thành POINT

            case "5":
            case "FIVE":
            case "PALM":
                return "FIVE";

            case "0":
            case "OK":
            case "O":
                return "OK";

            case "OUT":
            case "OPEN":
                return "OUT";

            default:
                return normalized;
        }
    }

    // ⭐ HÀM VẼ TỐI ƯU HÓA - VẼ THEO CHUYỂN ĐỘNG TAY TRONG KHÔNG KHÍ
    private void handleDrawingOptimized(String prediction, double normX, double normY) {
        if (drawingCanvas == null || gc == null) {
            System.out.println("❌ Canvas hoặc GC null!");
            return;
        }

        if (normX < 0 || normX > 1 || normY < 0 || normY > 1) {
            return;
        }

        double W = drawingCanvas.getWidth();
        double H = drawingCanvas.getHeight();

        if (W <= 0 || H <= 0) return;

        double drawX = (1 - normX) * W;
        double drawY = normY * H;

        long currentTime = System.currentTimeMillis();
        String cmdAction = "STOP";

        // CHẾ ĐỘ VẼ (POINT)
        if (prediction.equalsIgnoreCase("POINT")) {
            cmdAction = "POINT";

            if (!isDrawingMode) {
                final double fx = drawX, fy = drawY;

                Platform.runLater(() -> {
                    gc.setFill(Color.CYAN);
                    gc.setStroke(Color.CYAN);
                    gc.beginPath();
                    gc.moveTo(fx, fy);
                    gc.fillOval(fx - 3, fy - 3, 6, 6);
                });

                isDrawingMode = true;
                lastDrawX = drawX;
                lastDrawY = drawY;
                lastDrawTime = currentTime;

                System.out.println("✏️ Bắt đầu vẽ tại: (" + (int)drawX + ", " + (int)drawY + ")");
            } else {
                double distance = Math.sqrt(
                        Math.pow(drawX - lastDrawX, 2) + Math.pow(drawY - lastDrawY, 2)
                );

                if (distance > 2.0) {
                    final double fx = drawX, fy = drawY;
                    final double lx = lastDrawX, ly = lastDrawY;

                    Platform.runLater(() -> {
                        gc.setStroke(Color.CYAN);
                        gc.setLineWidth(3);
                        gc.strokeLine(lx, ly, fx, fy);
                    });

                    lastDrawX = drawX;
                    lastDrawY = drawY;
                    lastDrawTime = currentTime;
                }
            }
        }
        // CHẾ ĐỘ XÓA (FIVE)
        else if (prediction.equalsIgnoreCase("FIVE")) {
            cmdAction = "CLEAR";

            Platform.runLater(() -> {
                gc.clearRect(0, 0, W, H);
                showText("🧹 Đã xóa bảng", false);
            });

            isDrawingMode = false;
            lastDrawX = -1;
            lastDrawY = -1;

            System.out.println("🗑️ Đã xóa bảng vẽ");
        }
        // CHẾ ĐỘ DỪNG (FIST)
        else if (prediction.equalsIgnoreCase("FIST")) {
            if (isDrawingMode) {
                isDrawingMode = false;
                lastDrawX = -1;
                lastDrawY = -1;
                System.out.println("✋ Dừng vẽ");
                Platform.runLater(() -> showText("⏸️ Đã dừng vẽ", false));
            }
        }

        // GỬI WEBSOCKET
        if (webSocketClient != null &&
                (currentTime - lastWebSocketSendTime) > WEBSOCKET_SEND_INTERVAL) {
            String drawData = String.format("#DRAW:%s:%.4f:%.4f", cmdAction, normX, normY);
            webSocketClient.sendSignLanguageData(drawData);
            lastWebSocketSendTime = currentTime;
        }
    }
    private void handleMenuNavigation(String cmd) {
        String command = cmd.toUpperCase();

        switch (command) {
            case "1":  // ← Nhận "1" (đã được convert từ POINT)
                if (menuContentArea != null) {
                    menuContentArea.setText("=== 🕒 LỊCH SỬ CHAT ===\n\n" +
                            (chatHistory.length() == 0 ? "(Trống)" : chatHistory.toString()));
                }
                System.out.println("📜 Menu: Chọn Option 1 - Lịch sử chat");
                break;

            case "2":
                if (menuContentArea != null) {
                    StringBuilder list = new StringBuilder("=== 📜 DANH SÁCH LỆNH ===\n");
                    macroDictionary.forEach((k, v) ->
                            list.append("➤ ").append(k).append(" : ").append(v).append("\n"));
                    menuContentArea.setText(list.toString());
                }
                System.out.println("📜 Menu: Chọn Option 2 - Danh sách lệnh");
                break;

            case "3":
            case "OUT":
                System.out.println("🚪 Menu: Đóng");
                closeMenu();
                break;

            default:
                // Kiểm tra macro
                if (macroDictionary.containsKey(command)) {
                    String text = macroDictionary.get(command);
                    if (webSocketClient != null) webSocketClient.sendSignLanguageData(text);
                    addToHistory(text, true);
                    if (menuContentArea != null) {
                        menuContentArea.setText("✅ Đã gửi: " + text +
                                "\n\n(POINT/1: Lịch sử | 2: Lệnh | 3: Thoát)");
                    }
                    System.out.println("✅ Menu: Thực thi macro - " + command);
                } else {
                    System.out.println("⚠️ Menu: Lệnh không hợp lệ - " + command);
                }
                break;
        }
    }


    private void openMenu() {
        isMenuOpen = true;
        if (menuLayout != null) {
            menuLayout.setVisible(true);
            handleMenuNavigation("2");
        }
        inputBuffer.setLength(0);
    }

    private void closeMenu() {
        isMenuOpen = false;
        if (menuLayout != null) {
            menuLayout.setVisible(false);
        }
        showText("", false);
    }

    private void sendRequestToApi(BufferedImage bImage) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(bImage, "jpg", bos);
            byte[] bytes = bos.toByteArray();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(API_URL))
                    .header("Content-Type", "application/octet-stream")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(bytes))
                    .build();

            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        if (response.statusCode() == 200) {
                            JSONObject json = new JSONObject(response.body());
                            if (json.optBoolean("success")) {
                                String pred = json.optString("prediction", "?");
                                double conf = json.optDouble("confidence", 0.0);
                                double fx = json.optDouble("finger_x", 0.0);
                                double fy = json.optDouble("finger_y", 0.0);

                                processPrediction(pred, conf, fx, fy);
                            }
                        }
                    });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void showText(String text, boolean highlight) {
        if (displayLabel == null) return;
        displayLabel.setText(text);
        if (highlight) {
            displayLabel.setStyle("-fx-text-fill: #FFFF00; -fx-font-size: 28px; -fx-font-weight: bold; " +
                    "-fx-background-color: rgba(0,0,0,0.8); -fx-padding: 15px; -fx-background-radius: 15px;");
            new Timer().schedule(new TimerTask() {
                @Override
                public void run() {
                    Platform.runLater(() -> {
                        if (displayLabel.getText().equals(text)) displayLabel.setText("");
                    });
                }
            }, 3000);
        } else {
            if (!text.isEmpty())
                displayLabel.setStyle("-fx-text-fill: #FFFFFF; -fx-font-size: 18px; " +
                        "-fx-background-color: rgba(0,0,0,0.5); -fx-padding: 8px; -fx-background-radius: 10px;");
            else
                displayLabel.setStyle("");
        }
    }

    private void updateDisplay(String text) {
        Platform.runLater(() -> {
            if (displayLabel != null) displayLabel.setText(text);
        });
    }
}