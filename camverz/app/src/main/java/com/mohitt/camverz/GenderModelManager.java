package com.mohitt.camverz;

import android.content.Context;
import android.graphics.Bitmap;

import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.support.common.FileUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.File;
import java.io.FileOutputStream;

public class GenderModelManager {

    private static GenderModelManager instance;
    private Interpreter interpreter;
    private static final String TAG = "GenderModelManager";
    private static final int INPUT_SIZE = 224;
    private Context appContext; // Keep reference to context for reinitializing

    private GenderModelManager(Context context) {
        this.appContext = context.getApplicationContext(); // Use app context to avoid memory leaks
        initializeInterpreter();
    }

    private void initializeInterpreter() {
        try {
            Interpreter.Options options = new Interpreter.Options();
            options.setNumThreads(4);
            
            // Load the TFLite model from assets - loadMappedFile returns MappedByteBuffer
            ByteBuffer modelData = FileUtil.loadMappedFile(appContext, "gender_model.tflite");
            interpreter = new Interpreter(modelData, options);
            
            android.util.Log.d(TAG, "Gender model loaded successfully");
        } catch (IOException e) {
            android.util.Log.e(TAG, "Error loading gender model: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static GenderModelManager getInstance(Context context) {
        if (instance == null) {
            instance = new GenderModelManager(context);
        }
        return instance;
    }

    /**
     * Predict gender from bitmap 
     * @param bitmap Input face image (224x224)
     * @return [maleProb, femaleProb] values
     */
    public float[] predict(Bitmap bitmap) {
        // ✅ Reinitialize interpreter if it was closed (singleton safety for retries)
        if (interpreter == null) {
            android.util.Log.d(TAG, "Interpreter was closed, reinitializing...");
            initializeInterpreter();
        }

        if (interpreter == null) {
            android.util.Log.e(TAG, "Interpreter not initialized");
            return new float[]{0f, 0f};
        }

        try {
            android.util.Log.d(TAG, "=== RUNNING INFERENCE ===");
            android.util.Log.d(TAG, "Input Bitmap: " + bitmap.getWidth() + "x" + bitmap.getHeight());
            
            // Log tensor info
            if (interpreter.getInputTensor(0) != null) {
                android.util.Log.d(TAG, "Tensor Type: " + 
                    interpreter.getInputTensor(0).dataType() + 
                    " | Shape: " + java.util.Arrays.toString(interpreter.getInputTensor(0).shape()));
            }
            
            ByteBuffer input = convertBitmap(bitmap);
            float[][] output = new float[1][2];

            interpreter.run(input, output);

            float male = output[0][0];
            float female = output[0][1];
            
            android.util.Log.d(TAG, "Raw Output - Male: " + String.format("%.4f", male) + 
                               ", Female: " + String.format("%.4f", female));
            
            return output[0]; // [maleProb, femaleProb]
        } catch (Exception e) {
            android.util.Log.e(TAG, "Error during prediction: " + e.getMessage());
            e.printStackTrace();
            return new float[]{0f, 0f};
        }
    }

    /**
     * Convert Bitmap to ByteBuffer with EfficientNet preprocessing
     * 
     * EXACT MATCH to Python's tf.keras.applications.efficientnet.preprocess_input
     * 
     * EfficientNet (TF mode, default):
     * img = img / 255.0
     * Maps [0, 255] → [0, 1]
     * 
     * CRITICAL: Must rewind buffer before returning (interpreter reads from position 0)
     */
    private ByteBuffer convertBitmap(Bitmap bitmap) {
        Bitmap resized = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true);

        ByteBuffer buffer = ByteBuffer.allocateDirect(4 * INPUT_SIZE * INPUT_SIZE * 3); // 4 bytes per float32
        buffer.order(ByteOrder.nativeOrder());

        int[] pixels = new int[INPUT_SIZE * INPUT_SIZE];
        resized.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE);

        for (int pixel : pixels) {
            // Extract RGB from Android Bitmap
            float r = ((pixel >> 16) & 0xFF) / 255.0f;
            float g = ((pixel >> 8) & 0xFF) / 255.0f;
            float b = (pixel & 0xFF) / 255.0f;

            // Write in RGB order
            buffer.putFloat(r);
            buffer.putFloat(g);
            buffer.putFloat(b);
        }

        // CRITICAL: Reset position to 0 for interpreter to read from beginning
        buffer.rewind();
        
        return buffer;
    }

    /**
     * Get gender prediction result with confidence
     * @param bitmap Input face image
     * @return GenderPrediction object with gender and confidence
     */
    public GenderPrediction getPrediction(Bitmap bitmap) {
        float[] result = predict(bitmap);
        float maleProb = result[0];
        float femaleProb = result[1];
        
        float sum = maleProb + femaleProb;
        android.util.Log.d(TAG, "Total Prob: " + String.format("%.4f", sum));
        
        String gender = maleProb > femaleProb ? "male" : "female";
        float confidence = Math.max(maleProb, femaleProb);
        float margin = Math.abs(maleProb - femaleProb);
        
        android.util.Log.d(TAG, "Prediction - Gender: " + gender + 
                ", Confidence: " + String.format("%.4f", confidence) +
                ", Margin: " + String.format("%.4f", margin));
        
        return new GenderPrediction(gender, confidence, maleProb, femaleProb);
    }

    public void close() {
        if (interpreter != null) {
            try {
                interpreter.close();
                interpreter = null; // Set to null so it can be reinitialized if needed
            } catch (Exception e) {
                android.util.Log.e(TAG, "Error closing interpreter: " + e.getMessage());
            }
        }
    }

    // Helper class for prediction result
    public static class GenderPrediction {
        public String gender;
        public float confidence;
        public float maleProb;
        public float femaleProb;

        public GenderPrediction(String gender, float confidence, float maleProb, float femaleProb) {
            this.gender = gender;
            this.confidence = confidence;
            this.maleProb = maleProb;
            this.femaleProb = femaleProb;
        }
    }
}
