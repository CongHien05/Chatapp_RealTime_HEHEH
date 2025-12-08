package org.example.danbainoso.tool;




import org.example.danbainoso.ai.SignLanguageRecognizer;


/**
 * Command-line tool to train sign language recognition model
 * Công cụ dòng lệnh để train model nhận diện ngôn ngữ ký hiệu
 *
 * Usage:
 * 1. Organize your images in folders:
 *    data/
 *      ├── A/
 *      │   ├── a1.jpg
 *      │   ├── a2.jpg
 *      │   └── ...
 *      ├── B/
 *      │   ├── b1.jpg
 *      │   └── ...
 *      └── C/
 *          └── ...
 *
 * 2. Run: java ModelTrainer [data_folder] [test_folder]
 *
 * Example: java ModelTrainer data test_data
 */
public class ModelTrainer {

    public static void main(String[] args) {
        System.out.println("╔════════════════════════════════════════════════╗");
        System.out.println("║  Sign Language Recognition Model Trainer      ║");
        System.out.println("║  Công cụ Train Model Nhận Diện Ký Hiệu       ║");
        System.out.println("╚════════════════════════════════════════════════╝");
        System.out.println();

        String dataFolder = "data";
        String testFolder = null;

        if (args.length > 0) {
            dataFolder = args[0];
        }

        if (args.length > 1) {
            testFolder = args[1];
        }

        try {
            SignLanguageRecognizer recognizer = new SignLanguageRecognizer();

            // Step 1: Train model
            System.out.println("📂 Training data folder: " + dataFolder);
            System.out.println("🔄 Starting training process...");
            System.out.println();

            long startTime = System.currentTimeMillis();
            recognizer.trainFromFolder(dataFolder);
            long trainingTime = System.currentTimeMillis() - startTime;

            System.out.println();
            System.out.println("✓ Training completed in " + trainingTime + "ms");
            System.out.println();

            // Step 2: Display recognized signs
            System.out.println("📋 Recognized Signs:");
            System.out.println("─────────────────────");
            for (String sign : recognizer.getAllSigns()) {
                System.out.println("  • " + sign);
            }
            System.out.println();

            // Step 3: Test accuracy (if test folder provided)
            if (testFolder != null) {
                System.out.println("🧪 Testing model accuracy...");
                System.out.println("📂 Test data folder: " + testFolder);
                System.out.println();

                double accuracy = recognizer.testAccuracy(testFolder);

                System.out.println();
                System.out.println("═══════════════════════════════════════════");
                System.out.printf("  ACCURACY: %.2f%%\n", accuracy);
                System.out.println("═══════════════════════════════════════════");
                System.out.println();
            }

            // Step 4: Interactive testing
            System.out.println("🎯 Model is ready for use!");
            System.out.println();
            System.out.println("You can now:");
            System.out.println("  1. Use it in the video call application");
            System.out.println("  2. Test individual images (see below)");
            System.out.println();

            // Step 5: Test a sample image if provided
            if (args.length > 2) {
                String testImagePath = args[2];
                System.out.println("Testing sample image: " + testImagePath);
                String result = recognizer.predict(testImagePath);
                System.out.println("Predicted sign: " + result);
                System.out.println();
            }

            System.out.println("✓ Model saved successfully!");
            System.out.println("  Location: models/sign_language_model.yml");
            System.out.println();
            System.out.println("═══════════════════════════════════════════");
            System.out.println("  Training Complete! 🎉");
            System.out.println("═══════════════════════════════════════════");

        } catch (Exception e) {
            System.err.println();
            System.err.println("❌ ERROR: " + e.getMessage());
            System.err.println();
            e.printStackTrace();
            System.exit(1);
        }
    }

    /**
     * Print usage instructions
     */
    private static void printUsage() {
        System.out.println("Usage:");
        System.out.println("  java ModelTrainer [data_folder] [test_folder] [sample_image]");
        System.out.println();
        System.out.println("Arguments:");
        System.out.println("  data_folder   - Folder containing training images (default: 'data')");
        System.out.println("  test_folder   - (Optional) Folder for accuracy testing");
        System.out.println("  sample_image  - (Optional) Single image to test prediction");
        System.out.println();
        System.out.println("Data Structure:");
        System.out.println("  data/");
        System.out.println("    ├── A/        (Folder for sign 'A')");
        System.out.println("    │   ├── a1.jpg");
        System.out.println("    │   ├── a2.jpg");
        System.out.println("    │   └── ...");
        System.out.println("    ├── B/        (Folder for sign 'B')");
        System.out.println("    └── ...");
        System.out.println();
        System.out.println("Examples:");
        System.out.println("  java ModelTrainer");
        System.out.println("  java ModelTrainer data test_data");
        System.out.println("  java ModelTrainer data test_data samples/test.jpg");
    }
}