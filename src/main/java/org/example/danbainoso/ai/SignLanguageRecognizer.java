package org.example.danbainoso.ai;

import org.bytedeco.javacpp.Loader;
import org.bytedeco.opencv.opencv_java;
import org.opencv.core.*;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.ml.KNearest;
import org.opencv.ml.Ml;
import org.example.danbainoso.utils.LoggerUtil;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Sign Language Recognition System using OpenCV ML (JavaCV wrapper)
 * Hệ thống nhận diện ngôn ngữ ký hiệu sử dụng OpenCV
 */
public class SignLanguageRecognizer {

    private KNearest knn;
    private Map<Integer, String> labelMap;
    private static final int FEATURE_SIZE = 64; // 8x8 grid
    private static final String MODEL_PATH = "models/sign_language_model.yml";
    private static final String LABEL_MAP_PATH = "models/label_map.txt";

    // ---------------------------------------------------------
    // ⭐ QUAN TRỌNG: Load thư viện Native qua JavaCV Loader
    // ---------------------------------------------------------
    static {
        try {
            // Thay vì dùng System.loadLibrary, ta dùng Loader của JavaCV
            // để tự động giải nén và load đúng file .dll/.so
            Loader.load(opencv_java.class);
            LoggerUtil.info("✓ OpenCV native library loaded successfully via JavaCV");
        } catch (Exception e) {
            LoggerUtil.error("Failed to load OpenCV native library", e);
            throw new RuntimeException("OpenCV load failed", e);
        }
    }

    public SignLanguageRecognizer() {
        this.knn = KNearest.create();
        this.knn.setDefaultK(5);
        this.knn.setIsClassifier(true);
        this.labelMap = new HashMap<>();
    }

    /**
     * Train model from images in data folder
     * Structure: data/A/*.jpg, data/B/*.jpg, data/C/*.jpg, etc.
     */
    public void trainFromFolder(String dataFolderPath) throws Exception {
        LoggerUtil.info("🎓 Starting training from folder: {}", dataFolderPath);

        Path dataPath = Paths.get(dataFolderPath);
        if (!Files.exists(dataPath)) {
            throw new FileNotFoundException("Data folder not found: " + dataFolderPath);
        }

        List<float[]> allFeatures = new ArrayList<>();
        List<Integer> allLabels = new ArrayList<>();
        int labelId = 0;

        // Get all subdirectories (each represents a sign/letter)
        File[] folders = dataPath.toFile().listFiles(File::isDirectory);
        if (folders == null || folders.length == 0) {
            throw new IllegalStateException("No subdirectories found in data folder");
        }

        Arrays.sort(folders, Comparator.comparing(File::getName));

        for (File folder : folders) {
            String signName = folder.getName();
            labelMap.put(labelId, signName);

            LoggerUtil.info("📁 Processing sign: {} (label={})", signName, labelId);

            // Get all jpg/png images in this folder
            File[] images = folder.listFiles((dir, name) ->
                    name.toLowerCase().endsWith(".jpg") ||
                            name.toLowerCase().endsWith(".jpeg") ||
                            name.toLowerCase().endsWith(".png")
            );

            if (images == null || images.length == 0) {
                LoggerUtil.warn("⚠ No images found for sign: {}", signName);
                continue;
            }

            int count = 0;
            for (File imgFile : images) {
                try {
                    float[] features = extractFeatures(imgFile.getAbsolutePath());
                    if (features != null) {
                        allFeatures.add(features);
                        allLabels.add(labelId);
                        count++;
                    }
                } catch (Exception e) {
                    LoggerUtil.error("Error processing image: {}", imgFile.getName(), e);
                }
            }

            LoggerUtil.info("  ✓ Processed {} images for sign: {}", count, signName);
            labelId++;
        }

        if (allFeatures.isEmpty()) {
            throw new IllegalStateException("No valid training data found");
        }

        LoggerUtil.info("📊 Total training samples: {}", allFeatures.size());
        LoggerUtil.info("📊 Total classes: {}", labelMap.size());

        // Convert to OpenCV Matrix format
        Mat trainData = new Mat(allFeatures.size(), FEATURE_SIZE, CvType.CV_32F);
        Mat trainLabels = new Mat(allLabels.size(), 1, CvType.CV_32S);

        for (int i = 0; i < allFeatures.size(); i++) {
            trainData.put(i, 0, allFeatures.get(i));
            trainLabels.put(i, 0, allLabels.get(i));
        }

        // Train KNN model
        LoggerUtil.info("🔄 Training KNN model...");
        boolean trained = knn.train(trainData, Ml.ROW_SAMPLE, trainLabels);

        if (!trained) {
            throw new RuntimeException("KNN training failed");
        }

        LoggerUtil.info("✓ Training completed successfully!");

        // Save model
        saveModel();

        // Cleanup large matrices
        trainData.release();
        trainLabels.release();
    }


    /**
     * Extract features from image
     * Steps: Grayscale -> Resize (8x8) -> Histogram Equalization -> Normalize
     */
    private float[] extractFeatures(String imagePath) {
        try {
            Mat image = Imgcodecs.imread(imagePath);
            if (image.empty()) {
                LoggerUtil.warn("Cannot read image: {}", imagePath);
                return null;
            }
            float[] features = processMatToFeatures(image);
            image.release();
            return features;
        } catch (Exception e) {
            LoggerUtil.error("Error extracting features from: {}", imagePath, e);
            return null;
        }
    }

    /**
     * Shared logic to extract features from a Mat object
     * (Used by both training and real-time prediction)
     */
    private float[] processMatToFeatures(Mat image) {
        Mat gray = new Mat();
        Mat resized = new Mat();
        Mat equalized = new Mat();

        try {
            // 1. Convert to grayscale
            if (image.channels() > 1) {
                Imgproc.cvtColor(image, gray, Imgproc.COLOR_BGR2GRAY);
            } else {
                image.copyTo(gray);
            }

            // 2. Resize to 8x8 for feature extraction (simplified HOG-like)
            Imgproc.resize(gray, resized, new Size(8, 8));

            // 3. Apply histogram equalization for better contrast
            Imgproc.equalizeHist(resized, equalized);

            // 4. Extract features (pixel values normalized to 0-1)
            float[] features = new float[FEATURE_SIZE];
            for (int i = 0; i < 8; i++) {
                for (int j = 0; j < 8; j++) {
                    double[] pixel = equalized.get(i, j);
                    features[i * 8 + j] = (float) (pixel[0] / 255.0);
                }
            }
            return features;

        } finally {
            // Clean up matrices to prevent memory leaks
            gray.release();
            resized.release();
            equalized.release();
        }
    }

    /**
     * Predict sign from image file path
     */
    public String predict(String imagePath) {
        try {
            float[] features = extractFeatures(imagePath);
            return predictFromFeatures(features);
        } catch (Exception e) {
            LoggerUtil.error("Prediction error", e);
            return "Error";
        }
    }

    /**
     * Predict sign from Mat (for real-time video)
     */
    public String predictFromMat(Mat image) {
        try {
            float[] features = processMatToFeatures(image);
            return predictFromFeatures(features);
        } catch (Exception e) {
            LoggerUtil.error("Prediction error from Mat", e);
            return "Error";
        }
    }

    /**
     * Core prediction logic
     */
    private String predictFromFeatures(float[] features) {
        if (features == null) return "Unknown";

        Mat sample = new Mat(1, FEATURE_SIZE, CvType.CV_32F);
        Mat results = new Mat();

        try {
            sample.put(0, 0, features);

            // Find nearest neighbor
            float response = knn.findNearest(sample, 5, results);
            int label = (int) results.get(0, 0)[0];

            return labelMap.getOrDefault(label, "Unknown");
        } finally {
            sample.release();
            results.release();
        }
    }

    /**
     * Save trained model to file
     */
    public void saveModel() throws IOException {
        File modelDir = new File("models");
        if (!modelDir.exists()) {
            modelDir.mkdirs();
        }

        // Save KNN model
        knn.save(MODEL_PATH);
        LoggerUtil.info("✓ Model saved to: {}", MODEL_PATH);

        // Save label map
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(LABEL_MAP_PATH))) {
            for (Map.Entry<Integer, String> entry : labelMap.entrySet()) {
                writer.write(entry.getKey() + "=" + entry.getValue());
                writer.newLine();
            }
        }
        LoggerUtil.info("✓ Label map saved to: {}", LABEL_MAP_PATH);
    }

    /**
     * Load trained model from file
     */
    public void loadModel() throws IOException {
        File modelFile = new File(MODEL_PATH);
        if (!modelFile.exists()) {
            throw new FileNotFoundException("Model file not found: " + MODEL_PATH);
        }

        // Load KNN model
        knn = KNearest.load(MODEL_PATH);
        LoggerUtil.info("✓ Model loaded from: {}", MODEL_PATH);

        // Load label map
        labelMap.clear();
        try (BufferedReader reader = new BufferedReader(new FileReader(LABEL_MAP_PATH))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("=");
                if (parts.length == 2) {
                    labelMap.put(Integer.parseInt(parts[0]), parts[1]);
                }
            }
        }
        LoggerUtil.info("✓ Label map loaded: {} classes", labelMap.size());
    }

    /**
     * Check if model is trained
     */
    public boolean isModelTrained() {
        return knn != null && knn.isTrained();
    }

    /**
     * Get all recognized signs
     */
    public List<String> getAllSigns() {
        return new ArrayList<>(labelMap.values());
    }

    /**
     * Test accuracy on test folder
     */
    public double testAccuracy(String testFolderPath) throws Exception {
        LoggerUtil.info("🧪 Testing model accuracy...");

        Path testPath = Paths.get(testFolderPath);
        if (!Files.exists(testPath)) {
            throw new FileNotFoundException("Test folder not found: " + testFolderPath);
        }

        int correct = 0;
        int total = 0;

        File[] folders = testPath.toFile().listFiles(File::isDirectory);
        if (folders == null) return 0.0;

        for (File folder : folders) {
            String expectedSign = folder.getName();
            File[] images = folder.listFiles((dir, name) ->
                    name.toLowerCase().endsWith(".jpg") ||
                            name.toLowerCase().endsWith(".jpeg") ||
                            name.toLowerCase().endsWith(".png")
            );

            if (images == null) continue;

            for (File imgFile : images) {
                String predicted = predict(imgFile.getAbsolutePath());
                total++;
                if (predicted.equals(expectedSign)) {
                    correct++;
                }
            }
        }

        double accuracy = total > 0 ? (double) correct / total * 100 : 0.0;
        LoggerUtil.info("✓ Accuracy: {}/{} = {:.2f}%", correct, total, accuracy);

        return accuracy;
    }
}