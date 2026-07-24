package com.mohitt.camverz;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.media.ExifInterface;
import android.graphics.Matrix;
import android.os.Environment;
import java.io.FileOutputStream;
import android.content.ContentValues;
import android.provider.MediaStore;

public class VerificationActivity extends BaseActivity {

    private static final String TAG = "Liveness";
    private static final int COUNTDOWN = 3;

    private PreviewView cameraPreview;
    private TextView instructionText;
    private ImageView arrowImage;
    private TextView countdownText;
    private LinearLayout countdownContainer;
    private View step1, step2, step3;
    private FrameLayout instructionsContainer;
    private FrameLayout resultsContainer;
    private ImageView imageFront, imageLeft, imageRight;
    private Button submitButton, retakeButton, verifyGenderButton;
    private OvalFrameView ovalFrame;

    private FaceDetector faceDetector;
    private ImageCapture imageCapture;
    private Camera camera;  // Reference to control torch
    private ExecutorService cameraExecutor;
    private Handler mainHandler;

    private long stableStartTime = 0;
    private static final long STABILITY_THRESHOLD = 1000; // 1 second in milliseconds
    private Runnable countdownRunnable = null;

    private enum VerificationStep {
        FRONT(0, "LOOK FRONT"),
        LEFT(1, "LOOK RIGHT"),
        RIGHT(2, "LOOK LEFT");

        final int index;
        final String instruction;

        VerificationStep(int index, String instruction) {
            this.index = index;
            this.instruction = instruction;
        }
    }

    private VerificationStep currentStep = VerificationStep.FRONT;
    private boolean faceDetected = false;
    private boolean countdownInProgress = false;
    private boolean isReadyToCountdown = false; // Flag to prevent countdown until popup is dismissed
    private List<Bitmap> capturedFrames = new ArrayList<>();
    
    // Clean session-based approach (Python style)
    private VerificationSession verificationSession;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    
    // Gender verification
    private GenderModelManager genderModelManager;
    private String selectedGender = ""; // Will be fetched from Firebase
    private static final float GENDER_MATCH_THRESHOLD = 0.30f; // Margin threshold
    private boolean isGenderVerified = false; // Track if gender verification passed

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verification);

        // ✅ Request camera permission before proceeding
        requestCameraPermission();

        initializeUI();
        initializeFirebase();
        initializeFaceDetector();
        initializeGenderModel();
        fetchSelectedGender();
        
        // Initialize clean verification session (Python style)
        File sessionDir = new File(getExternalFilesDir(null), "verification_session");
        verificationSession = new VerificationSession(sessionDir);

        cameraExecutor = Executors.newSingleThreadExecutor();
        mainHandler = new Handler(Looper.getMainLooper());

        startCamera();
        
        // Show instructions popup
        showInstructionsPopup();
    }

    private void showInstructionsPopup() {
        androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(this);
        builder.setTitle("Follow the Instructions")
                .setMessage("• Keep your face in the center\n• Follow the arrow directions\n• Complete all 4 steps\n\nReady?")
                .setPositiveButton("Let's Go", (dialog, which) -> {
                    isReadyToCountdown = true; // User dismissed popup - NOW allow countdown to start
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    dialog.dismiss();
                    finish();
                })
                .setCancelable(false)
                .show();
    }

    private void initializeUI() {
        cameraPreview = findViewById(R.id.camera_preview);
        instructionText = findViewById(R.id.instruction_text);
        arrowImage = findViewById(R.id.arrow_image);
        countdownText = findViewById(R.id.countdown_text);
        countdownContainer = findViewById(R.id.countdown_container);
        step1 = findViewById(R.id.step_1);
        step2 = findViewById(R.id.step_2);
        step3 = findViewById(R.id.step_3);
        instructionsContainer = findViewById(R.id.instructions_container);
        resultsContainer = findViewById(R.id.results_container);
        imageFront = findViewById(R.id.image_front);
        imageLeft = findViewById(R.id.image_left);
        imageRight = findViewById(R.id.image_right);
        submitButton = findViewById(R.id.submit_verification_button);
        retakeButton = findViewById(R.id.retake_button);
        verifyGenderButton = findViewById(R.id.verify_gender_button);
        ovalFrame = findViewById(R.id.oval_frame);

        // Set default cyan color for oval frame
        if (ovalFrame != null) {
            ovalFrame.setStrokeColor(0xFF00D9FF);
        }

        // Initialize button states
        submitButton.setEnabled(false);
        submitButton.setAlpha(0.5f);
        isGenderVerified = false;

        updateInstructionUI();
        updateProgressIndicators();

        findViewById(R.id.back_button).setOnClickListener(v -> finish());
        verifyGenderButton.setOnClickListener(v -> performGenderVerification());
        submitButton.setOnClickListener(v -> submitVerification());
        retakeButton.setOnClickListener(v -> restartVerification());
    }

    private void initializeFirebase() {
        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    private void initializeFaceDetector() {
        faceDetector = FaceDetection.getClient();
        Log.d(TAG, "Face detector initialized");
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalGetImage.class)
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(cameraPreview.getSurfaceProvider());

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setFlashMode(ImageCapture.FLASH_MODE_ON)  // 📸 Always enable flash
                        .build();

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, proxy -> {
                    try {
                        android.media.Image mediaImage = proxy.getImage();
                        int rotationDegrees = proxy.getImageInfo().getRotationDegrees();
                        InputImage image = InputImage.fromMediaImage(mediaImage, rotationDegrees);

                        int frameWidth = proxy.getWidth();
                        int frameHeight = proxy.getHeight();

                        faceDetector.process(image)
                                .addOnSuccessListener(faces -> {
                                    if (!faces.isEmpty()) {
                                        com.google.mlkit.vision.face.Face face = faces.get(0);

                                        boolean isInside = isFaceInsideOval(face, frameWidth, frameHeight);
                                        boolean isBigEnough = isFaceBigEnough(face, frameWidth, frameHeight);
                                        boolean isCorrectDir = isCorrectDirection(face);

                                        mainHandler.post(() -> {
                                            if (isInside && isBigEnough && isCorrectDir) {
                                                showGreenState();

                                                if (stableStartTime == 0) {
                                                    stableStartTime = System.currentTimeMillis();
                                                }

                                                if (System.currentTimeMillis() - stableStartTime > STABILITY_THRESHOLD) {
                                                    if (!countdownInProgress && !faceDetected && isReadyToCountdown) {
                                                        faceDetected = true;
                                                        startCountdown();
                                                    }
                                                }
                                            } else {
                                                showRedState();
                                                stableStartTime = 0;
                                                
                                                // Cancel countdown if face becomes invalid during countdown
                                                if (countdownInProgress) {
                                                    cancelCountdown();
                                                } else {
                                                    countdownContainer.setVisibility(View.GONE);
                                                }
                                            }
                                        });
                                    } else {
                                        faceDetected = false;
                                        stableStartTime = 0;
                                        
                                        // Cancel countdown if face disappears during countdown
                                        if (countdownInProgress) {
                                            mainHandler.post(this::cancelCountdown);
                                        } else {
                                            mainHandler.post(() -> {
                                                countdownContainer.setVisibility(View.GONE);
                                                showRedState();
                                            });
                                        }
                                    }
                                })
                                .addOnFailureListener(e -> Log.e(TAG, "Face detection failed", e))
                                // 🔴 CRITICAL: Only close imageProxy after processing completes (success or failure)
                                .addOnCompleteListener(task -> {
                                    try {
                                        proxy.close();
                                    } catch (Exception e) {
                                        Log.e(TAG, "Error closing imageProxy", e);
                                    }
                                });
                    } catch (Exception e) {
                        Log.e(TAG, "Error analyzing frame", e);
                        // Close proxy if error occurs before async processing
                        try {
                            proxy.close();
                        } catch (Exception closeErr) {
                            Log.e(TAG, "Error closing proxy in catch block", closeErr);
                        }
                    }
                });

                CameraSelector cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA;

                cameraProvider.unbindAll();
                camera = cameraProvider.bindToLifecycle(
                        (LifecycleOwner) this,
                        cameraSelector,
                        preview,
                        imageCapture,
                        imageAnalysis
                );

                // 🔦 Enable torch (continuous flash) if device has flash
                if (camera.getCameraInfo().hasFlashUnit()) {
                    try {
                        camera.getCameraControl().enableTorch(true);
                        Log.d(TAG, "✅ Flash/Torch enabled for better image quality");
                    } catch (Exception e) {
                        Log.e(TAG, "Error enabling torch", e);
                    }
                }

                Log.d(TAG, "Camera started successfully");
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Error starting camera", e);
                Toast.makeText(this, "Camera initialization failed", Toast.LENGTH_SHORT).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void startCountdown() {
        if (countdownInProgress) return;
        countdownInProgress = true;
        countdownContainer.setVisibility(View.VISIBLE);

        for (int i = COUNTDOWN; i > 0; i--) {
            final int count = i;
            mainHandler.postDelayed(() -> {
                if (countdownText != null && countdownInProgress) {
                    countdownText.setText(String.valueOf(count));
                }
            }, (COUNTDOWN - i) * 1000L);
        }

        countdownRunnable = this::captureImage;
        mainHandler.postDelayed(countdownRunnable, COUNTDOWN * 1000L);
    }

    private void cancelCountdown() {
        if (!countdownInProgress) return;
        
        countdownInProgress = false;
        stableStartTime = 0;
        faceDetected = false;
        
        // Remove pending capture callback
        if (countdownRunnable != null) {
            mainHandler.removeCallbacks(countdownRunnable);
            countdownRunnable = null;
        }
        
        countdownContainer.setVisibility(View.GONE);
        showRedState();
        
        Log.d(TAG, "Countdown cancelled - face invalid");
    }

    /**
     * Apply EXIF rotation to bitmap (fixes rotated/sideways images)
     * Camera images have EXIF orientation metadata that BitmapFactory ignores
     */
    private Bitmap applyExifRotation(Bitmap bitmap, String imagePath) {
        try {
            ExifInterface exif = new ExifInterface(imagePath);
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            
            float rotationDegrees = 0f;
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    rotationDegrees = 90f;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    rotationDegrees = 180f;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    rotationDegrees = 270f;
                    break;
                case ExifInterface.ORIENTATION_NORMAL:
                default:
                    return bitmap; // No rotation needed
            }
            
            // Apply rotation matrix
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            
            // Recycle original if different
            if (rotated != bitmap) {
                bitmap.recycle();
            }
            
            Log.d(TAG, "✅ Applied EXIF rotation: " + rotationDegrees + "°");
            return rotated;
        } catch (Exception e) {
            Log.e(TAG, "Error applying EXIF rotation", e);
            return bitmap; // Return original if error
        }
    }

    private void captureImage() {
        countdownContainer.setVisibility(View.GONE);
        countdownInProgress = false;
        stableStartTime = 0;
        faceDetected = false;
        countdownRunnable = null;

        // Reset oval frame and instruction text to default colors
        if (ovalFrame != null) {
            ovalFrame.setStrokeColor(0xFF00D9FF);
        }
        if (instructionText != null) {
            instructionText.setTextColor(0xFF00D9FF);
        }

        File outputDir = getCacheDir();
        File photoFile = new File(outputDir, "verification_" + System.currentTimeMillis() + ".jpg");

        ImageCapture.OutputFileOptions outputOptions = new ImageCapture.OutputFileOptions.Builder(photoFile)
                .build();

        imageCapture.takePicture(outputOptions, cameraExecutor, new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults output) {
                Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(photoFile.getAbsolutePath());
                if (bitmap != null) {
                    // Apply EXIF rotation to fix sideways/rotated images
                    bitmap = applyExifRotation(bitmap, photoFile.getAbsolutePath());
                    
                    // Save to session based on current step (Python style)
                    if (currentStep == VerificationStep.FRONT) {
                        verificationSession.setFront(bitmap);
                        Log.d(TAG, "Captured FRONT image");
                    } else if (currentStep == VerificationStep.LEFT) {
                        verificationSession.setLeft(bitmap);
                        Log.d(TAG, "Captured LEFT image");
                    } else if (currentStep == VerificationStep.RIGHT) {
                        verificationSession.setRight(bitmap);
                        Log.d(TAG, "Captured RIGHT image");
                    }
                    
                    // Also add to display list
                    capturedFrames.add(bitmap);
                    Log.d(TAG, "Images captured: " + capturedFrames.size() + "/3");

                    if (verificationSession.isComplete()) {
                        mainHandler.post(VerificationActivity.this::showResults);
                    } else {
                        mainHandler.post(VerificationActivity.this::moveToNextStep);
                    }
                }
                faceDetected = false;
            }

            @Override
            public void onError(ImageCaptureException exception) {
                Log.e(TAG, "Photo capture failed", exception);
                mainHandler.post(() -> {
                    Toast.makeText(VerificationActivity.this, "Failed to capture image. Try again.", Toast.LENGTH_SHORT).show();
                    faceDetected = false;
                });
            }
        });
    }

    private void moveToNextStep() {
        if (currentStep.index < 2) {
            currentStep = VerificationStep.values()[currentStep.index + 1];
            updateInstructionUI();
            updateProgressIndicators();
            Log.d(TAG, "Moving to: " + currentStep.instruction);
        }
    }

    private void updateInstructionUI() {
        instructionText.setText(currentStep.instruction);
        rotateArrow();
    }

    private void rotateArrow() {
        switch (currentStep) {
            case FRONT:
                arrowImage.setRotation(180); // Arrow pointing down (look down at camera)
                break;
            case LEFT:
                arrowImage.setRotation(180); // Arrow pointing left
                break;
            case RIGHT:
                arrowImage.setRotation(0); // Arrow pointing down (same as FRONT)
                break;
        }
    }

    private void updateProgressIndicators() {
        View[] steps = {step1, step2, step3};
        for (int i = 0; i < steps.length; i++) {
            if (i < currentStep.index) {
                steps[i].setBackground(ContextCompat.getDrawable(this, R.drawable.bg_neon_button_pill));
            } else if (i == currentStep.index) {
                steps[i].setBackground(ContextCompat.getDrawable(this, R.drawable.bg_neon_button_pill));
            } else {
                steps[i].setBackgroundColor(0x44FFFFFF);
            }
        }
    }

    private void showResults() {
        // Disable torch when showing results (camera not needed anymore)
        if (camera != null) {
            try {
                camera.getCameraControl().enableTorch(false);
            } catch (Exception e) {
                Log.e(TAG, "Error disabling torch", e);
            }
        }
        
        instructionsContainer.setVisibility(View.GONE);
        resultsContainer.setVisibility(View.VISIBLE);

        if (capturedFrames.size() == 3) {
            imageFront.setImageBitmap(capturedFrames.get(0));
            imageLeft.setImageBitmap(capturedFrames.get(1));
            imageRight.setImageBitmap(capturedFrames.get(2));
            Log.d(TAG, "Results displayed");
            
            // 📸 Add long-press listeners to save images
            imageFront.setOnLongClickListener(v -> {
                saveBitmapToGallery(capturedFrames.get(0), "front");
                return true;
            });
            
            imageLeft.setOnLongClickListener(v -> {
                saveBitmapToGallery(capturedFrames.get(1), "left");
                return true;
            });
            
            imageRight.setOnLongClickListener(v -> {
                saveBitmapToGallery(capturedFrames.get(2), "right");
                return true;
            });
        }
    }

    /**
     * Save bitmap to device gallery/Pictures folder
     * Accessible via long-press on the image
     */
    private void saveBitmapToGallery(Bitmap bitmap, String position) {
        try {
            String filename = "Camverz_" + position + "_" + System.currentTimeMillis() + ".jpg";
            
            // Use MediaStore for Android 10+, or direct file access for older versions
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, filename);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES);
            
            android.net.Uri imageUri = this.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            
            if (imageUri != null) {
                FileOutputStream fos = (FileOutputStream) this.getContentResolver().openOutputStream(imageUri);
                if (fos != null) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos);
                    fos.close();
                    
                    Log.d(TAG, "✅ Image saved: " + filename);
                    Toast.makeText(this, "✅ " + position + " image saved to Pictures", Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error saving image: " + e.getMessage());
            Toast.makeText(this, "❌ Failed to save image", Toast.LENGTH_SHORT).show();
        }
    }

    private void submitVerification() {
        // ✅ Gender verification already passed, just submit to Firebase
        if (!isGenderVerified) {
            Toast.makeText(this, "Please verify gender first", Toast.LENGTH_SHORT).show();
            return;
        }

        String uid = mAuth.getCurrentUser().getUid();

        Map<String, Object> verificationData = new HashMap<>();
        verificationData.put("verificationStatus", "pending");
        verificationData.put("verificationDate", System.currentTimeMillis());
        verificationData.put("livenessVerified", true);
        verificationData.put("genderVerified", true);
        verificationData.put("verified", true); // ✅ Set verified badge to true

        db.collection("users").document(uid).update(verificationData)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(this, "✅ Verification submitted successfully! Your profile is now verified.", Toast.LENGTH_SHORT).show();
                    
                    // ✅ Return result code to parent activities so they also finish
                    setResult(RESULT_OK);
                    finish();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Error submitting verification", e);
                    Toast.makeText(this, "Failed to submit verification", Toast.LENGTH_SHORT).show();
                });
    }

    private void restartVerification() {
        // Re-enable torch for retry
        if (camera != null) {
            try {
                camera.getCameraControl().enableTorch(true);
            } catch (Exception e) {
                Log.e(TAG, "Error re-enabling torch", e);
            }
        }
        
        // Clear session and delete files
        verificationSession.clear();
        verificationSession.deleteFiles();
        capturedFrames.clear();
        currentStep = VerificationStep.FRONT;
        updateInstructionUI();
        updateProgressIndicators();
        resultsContainer.setVisibility(View.GONE);
        instructionsContainer.setVisibility(View.VISIBLE);
        faceDetected = false;
        countdownInProgress = false;
        stableStartTime = 0;
        isReadyToCountdown = false; // Reset the flag - user must confirm popup again
        isGenderVerified = false; // Reset gender verification status
        
        // Reset button states
        submitButton.setEnabled(false);
        submitButton.setAlpha(0.5f);
        retakeButton.setEnabled(true); // ✅ Re-enable retake button
        retakeButton.setAlpha(1f);
        verifyGenderButton.setText("Verify Gender");
        verifyGenderButton.setEnabled(true);
        
        // Cancel any pending countdown
        if (countdownRunnable != null) {
            mainHandler.removeCallbacks(countdownRunnable);
            countdownRunnable = null;
        }
        
        // Reset oval frame to default cyan color
        if (ovalFrame != null) {
            ovalFrame.setStrokeColor(0xFF00D9FF);
        }
        
        // Reset instruction text color
        if (instructionText != null) {
            instructionText.setTextColor(0xFF00D9FF);
        }
        
        // Show instructions popup again
        showInstructionsPopup();
    }

    // ========== OVAL FRAME LOGIC ==========

    /**
     * Check if face center is inside the oval boundary
     */
    private boolean isFaceInsideOval(com.google.mlkit.vision.face.Face face, int previewWidth, int previewHeight) {
        float centerX = face.getBoundingBox().centerX();
        float centerY = face.getBoundingBox().centerY();

        float ovalCenterX = previewWidth / 2f;
        float ovalCenterY = previewHeight / 2f;

        float ovalRadiusX = previewWidth * 0.35f;
        float ovalRadiusY = previewHeight * 0.45f;

        // Ellipse equation: (x/a)² + (y/b)² <= 1
        float dx = (centerX - ovalCenterX) / ovalRadiusX;
        float dy = (centerY - ovalCenterY) / ovalRadiusY;

        boolean inside = (dx * dx + dy * dy) <= 1;
        Log.d(TAG, "Face center: (" + centerX + ", " + centerY + "), Inside oval: " + inside);
        return inside;
    }

    /**
     * Check if face size is sufficient (at least 25% of frame area)
     */
    private boolean isFaceBigEnough(com.google.mlkit.vision.face.Face face, int frameWidth, int frameHeight) {
        float faceWidth = face.getBoundingBox().width();
        float faceHeight = face.getBoundingBox().height();
        float faceArea = faceWidth * faceHeight;
        float frameArea = frameWidth * frameHeight;
        
        boolean bigEnough = (faceArea / frameArea) > 0.25f;
        Log.d(TAG, "Face area ratio: " + (faceArea / frameArea) + ", Big enough: " + bigEnough);
        return bigEnough;
    }

    /**
     * Check if face is looking in the correct direction
     * Accounts for front camera mirroring
     */
    private boolean isCorrectDirection(com.google.mlkit.vision.face.Face face) {
        float yaw = -face.getHeadEulerAngleY(); // Negate for mirrored front camera
        float pitch = face.getHeadEulerAngleX();
        float roll = face.getHeadEulerAngleZ();

        switch (currentStep) {
            case FRONT:
                // Face should be looking straight (yaw close to 0)
                boolean frontOk = Math.abs(yaw) < 20 && Math.abs(pitch) < 20;
                Log.d(TAG, "FRONT check - yaw: " + yaw + ", pitch: " + pitch + ", OK: " + frontOk);
                return frontOk;

            case LEFT:
                // Face should be looking left (positive yaw after negation)
                boolean leftOk = yaw > 20 && Math.abs(pitch) < 20;
                Log.d(TAG, "LEFT check - yaw: " + yaw + ", pitch: " + pitch + ", OK: " + leftOk);
                return leftOk;

            case RIGHT:
                // Face should be looking right (negative yaw after negation)
                boolean rightOk = yaw < -20 && Math.abs(pitch) < 20;
                Log.d(TAG, "RIGHT check - yaw: " + yaw + ", pitch: " + pitch + ", OK: " + rightOk);
                return rightOk;

            default:
                return false;
        }
    }

    /**
     * Show green feedback - face is in correct position
     */
    private void showGreenState() {
        if (ovalFrame != null) {
            ovalFrame.setStrokeColor(0xFF00FF00); // Green
        }
        if (instructionText != null) {
            instructionText.setTextColor(0xFF00FF00); // Green
        }
    }

    /**
     * Show red feedback - face is not in correct position
     */
    private void showRedState() {
        if (ovalFrame != null) {
            ovalFrame.setStrokeColor(0xFFFF0000); // Red
        }
        if (instructionText != null) {
            instructionText.setTextColor(0xFFFF0000); // Red
        }
    }

    // ========== GENDER VERIFICATION LOGIC ==========

    private void initializeGenderModel() {
        try {
            genderModelManager = GenderModelManager.getInstance(this);
            Log.d(TAG, "Gender model initialized");
        } catch (Exception e) {
            Log.e(TAG, "Error initializing gender model", e);
            Toast.makeText(this, "Error loading gender model", Toast.LENGTH_SHORT).show();
        }
    }

    // ✅ Request camera permission with simple popup (only Allow button)
    private void requestCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Permission not granted - show popup and request
            androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(this);
            builder.setTitle("Camera Permission Required")
                    .setMessage("We need camera access to verify your identity. Please allow camera permission to proceed.")
                    .setPositiveButton("Allow", (dialog, which) -> {
                        dialog.dismiss();
                        // Request permission
                        ActivityCompat.requestPermissions(this,
                                new String[]{android.Manifest.permission.CAMERA},
                                100);
                    })
                    .setCancelable(false)
                    .show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100) {
            if (grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "✅ Camera permission granted");
            } else {
                Log.e(TAG, "❌ Camera permission denied");
                Toast.makeText(this, "Camera permission is required for verification", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    private void fetchSelectedGender() {
        String userId = mAuth.getCurrentUser().getUid();
        db.collection("users").document(userId).get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        selectedGender = documentSnapshot.getString("gender");
                        if (selectedGender != null) {
                            selectedGender = selectedGender.toLowerCase().trim();
                            Log.d(TAG, "Selected gender fetched: " + selectedGender);
                        } else {
                            Log.w(TAG, "Gender not set in profile");
                            selectedGender = "";
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Error fetching selected gender", e);
                    Toast.makeText(this, "Failed to fetch profile info", Toast.LENGTH_SHORT).show();
                });
    }

    /**
     * Handle "Verify Gender" button click
     * Performs gender verification on 3 captured images (Python style)
     */
    private void performGenderVerification() {
        // Check if all images captured
        if (!verificationSession.isComplete()) {
            Toast.makeText(this, "All 3 images must be captured", Toast.LENGTH_SHORT).show();
            return;
        }

        if (genderModelManager == null) {
            Toast.makeText(this, "Gender model not initialized", Toast.LENGTH_SHORT).show();
            return;
        }

        if (selectedGender == null || selectedGender.isEmpty()) {
            Toast.makeText(this, "Selected gender not found in profile", Toast.LENGTH_SHORT).show();
            return;
        }

        // Disable button during verification
        verifyGenderButton.setEnabled(false);

        // Run verification in background thread
        new Thread(() -> {
            try {
                // Get predictions from 3 saved images (Python style - no live frame inference)
                Log.d(TAG, "\n=== INFERENCE ON CAPTURED IMAGES ===");
                
                float[] pred1 = genderModelManager.predict(verificationSession.getFront());
                Log.d(TAG, "FRONT: Male=" + String.format("%.4f", pred1[0]) + ", Female=" + String.format("%.4f", pred1[1]));
                
                float[] pred2 = genderModelManager.predict(verificationSession.getLeft());
                Log.d(TAG, "LEFT:  Male=" + String.format("%.4f", pred2[0]) + ", Female=" + String.format("%.4f", pred2[1]));
                
                float[] pred3 = genderModelManager.predict(verificationSession.getRight());
                Log.d(TAG, "RIGHT: Male=" + String.format("%.4f", pred3[0]) + ", Female=" + String.format("%.4f", pred3[1]));
                
                // Calculate averages
                float maleAvg = (pred1[0] + pred2[0] + pred3[0]) / 3f;
                float femaleAvg = (pred1[1] + pred2[1] + pred3[1]) / 3f;
                float margin = Math.abs(maleAvg - femaleAvg);
                
                String predictedGender = maleAvg > femaleAvg ? "male" : "female";
                
                Log.d(TAG, "\n=== VERIFICATION RESULT ===");
                Log.d(TAG, "Male Average:   " + String.format("%.4f", maleAvg));
                Log.d(TAG, "Female Average: " + String.format("%.4f", femaleAvg));
                Log.d(TAG, "Margin:         " + String.format("%.4f", margin));
                Log.d(TAG, "Predicted:      " + predictedGender);
                Log.d(TAG, "Selected:       " + selectedGender);
                Log.d(TAG, "Threshold:      " + GENDER_MATCH_THRESHOLD);
                Log.d(TAG, "\nSession files saved to: " + verificationSession.getFrontFile().getParent());

                // Update UI on main thread
                mainHandler.post(() -> {
                    verifyGenderButton.setEnabled(true);

                    // Check if verification passed
                    if (!predictedGender.equalsIgnoreCase(selectedGender)) {
                        // Gender mismatch
                        Toast.makeText(VerificationActivity.this, 
                                "Gender mismatch (predicted: " + predictedGender + ")", 
                                Toast.LENGTH_LONG).show();
                        isGenderVerified = false;
                        submitButton.setEnabled(false);
                        submitButton.setAlpha(0.5f);
                        return;
                    }

                    // ✅ Gender matches - verification passed! (No confidence check if gender matches)
                    isGenderVerified = true;
                    Toast.makeText(VerificationActivity.this, 
                            "✅ Gender Verified! (" + predictedGender + ")", 
                            Toast.LENGTH_SHORT).show();

                    // Enable submit button
                    submitButton.setEnabled(true);
                    submitButton.setAlpha(1f);
                    // ✅ Disable retake button after verification
                    retakeButton.setEnabled(false);
                    retakeButton.setAlpha(0.5f);
                    // Update verify button to show success
                    verifyGenderButton.setText("Verified ✓");
                    verifyGenderButton.setEnabled(false);
                });
            } catch (Exception e) {
                Log.e(TAG, "Error during verification: " + e.getMessage());
                mainHandler.post(() -> {
                    verifyGenderButton.setEnabled(true);
                    Toast.makeText(VerificationActivity.this,
                            "Verification error: " + e.getMessage(),
                            Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        
        // Disable torch to save battery
        if (camera != null) {
            try {
                camera.getCameraControl().enableTorch(false);
                Log.d(TAG, "🔦 Torch disabled");
            } catch (Exception e) {
                Log.e(TAG, "Error disabling torch", e);
            }
        }
        
        // Cancel any pending countdown
        if (countdownRunnable != null) {
            mainHandler.removeCallbacks(countdownRunnable);
            countdownRunnable = null;
        }
        
        if (faceDetector != null) {
            try {
                faceDetector.close();
            } catch (Exception e) {
                Log.e(TAG, "Error closing face detector", e);
            }
        }

        // ✅ Don't close genderModelManager - it's a singleton that should live for app lifetime
        // genderModelManager.close(); // Removed to allow retries

        cameraExecutor.shutdown();
    }
}


