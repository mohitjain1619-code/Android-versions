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

public class VerificationActivity extends BaseActivity {

    private static final String TAG = "Liveness";
    private static final int COUNTDOWN = 5;

    private PreviewView cameraPreview;
    private TextView instructionText;
    private ImageView arrowImage;
    private TextView countdownText;
    private LinearLayout countdownContainer;
    private View step1, step2, step3, step4;
    private FrameLayout instructionsContainer;
    private FrameLayout resultsContainer;
    private ImageView imageFront, imageLeft, imageRight, imageUp;
    private Button submitButton, retakeButton;

    private FaceDetector faceDetector;
    private ImageCapture imageCapture;
    private ExecutorService cameraExecutor;
    private Handler mainHandler;

    private enum VerificationStep {
        FRONT(0, "LOOK FRONT"),
        LEFT(1, "LOOK LEFT"),
        RIGHT(2, "LOOK RIGHT"),
        UP(3, "LOOK UP");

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
    private List<Bitmap> capturedFrames = new ArrayList<>();

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verification);

        initializeUI();
        initializeFirebase();
        initializeFaceDetector();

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
        step4 = findViewById(R.id.step_4);
        instructionsContainer = findViewById(R.id.instructions_container);
        resultsContainer = findViewById(R.id.results_container);
        imageFront = findViewById(R.id.image_front);
        imageLeft = findViewById(R.id.image_left);
        imageRight = findViewById(R.id.image_right);
        imageUp = findViewById(R.id.image_up);
        submitButton = findViewById(R.id.submit_verification_button);
        retakeButton = findViewById(R.id.retake_button);

        updateInstructionUI();
        updateProgressIndicators();

        findViewById(R.id.back_button).setOnClickListener(v -> finish());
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
                        .build();

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, proxy -> {
                    try {
                        android.media.Image mediaImage = proxy.getImage();
                        InputImage image = InputImage.fromMediaImage(mediaImage, proxy.getImageInfo().getRotationDegrees());

                        faceDetector.process(image)
                                .addOnSuccessListener(faces -> {
                                    if (!faces.isEmpty()) {
                                        if (!countdownInProgress && !faceDetected) {
                                            faceDetected = true;
                                            mainHandler.post(this::startCountdown);
                                        }
                                    } else {
                                        faceDetected = false;
                                        if (!countdownInProgress) {
                                            mainHandler.post(() -> countdownContainer.setVisibility(View.GONE));
                                        }
                                    }
                                })
                                .addOnFailureListener(e -> Log.e(TAG, "Face detection failed", e));
                    } catch (Exception e) {
                        Log.e(TAG, "Error analyzing frame", e);
                    } finally {
                        proxy.close();
                    }
                });

                CameraSelector cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA;

                cameraProvider.unbindAll();
                Camera camera = cameraProvider.bindToLifecycle(
                        (LifecycleOwner) this,
                        cameraSelector,
                        preview,
                        imageCapture,
                        imageAnalysis
                );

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
                if (countdownText != null) {
                    countdownText.setText(String.valueOf(count));
                }
            }, (COUNTDOWN - i) * 1000L);
        }

        mainHandler.postDelayed(this::captureImage, COUNTDOWN * 1000L);
    }

    private void captureImage() {
        countdownContainer.setVisibility(View.GONE);
        countdownInProgress = false;

        File outputDir = getCacheDir();
        File photoFile = new File(outputDir, "verification_" + System.currentTimeMillis() + ".jpg");

        ImageCapture.OutputFileOptions outputOptions = new ImageCapture.OutputFileOptions.Builder(photoFile)
                .build();

        imageCapture.takePicture(outputOptions, cameraExecutor, new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults output) {
                Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(photoFile.getAbsolutePath());
                if (bitmap != null) {
                    capturedFrames.add(bitmap);
                    Log.d(TAG, "Image captured: " + capturedFrames.size() + "/4");

                    if (capturedFrames.size() == 4) {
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
        if (currentStep.index < 3) {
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
                arrowImage.setRotation(90); // Arrow pointing left
                break;
            case RIGHT:
                arrowImage.setRotation(270); // Arrow pointing right
                break;
            case UP:
                arrowImage.setRotation(0); // Arrow pointing up
                break;
        }
    }

    private void updateProgressIndicators() {
        View[] steps = {step1, step2, step3, step4};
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
        instructionsContainer.setVisibility(View.GONE);
        resultsContainer.setVisibility(View.VISIBLE);

        if (capturedFrames.size() == 4) {
            imageFront.setImageBitmap(capturedFrames.get(0));
            imageLeft.setImageBitmap(capturedFrames.get(1));
            imageRight.setImageBitmap(capturedFrames.get(2));
            imageUp.setImageBitmap(capturedFrames.get(3));
            Log.d(TAG, "Results displayed");
        }
    }

    private void submitVerification() {
        String uid = mAuth.getCurrentUser().getUid();

        Map<String, Object> verificationData = new HashMap<>();
        verificationData.put("verificationStatus", "pending");
        verificationData.put("verificationDate", System.currentTimeMillis());
        verificationData.put("livenessVerified", true);

        db.collection("users").document(uid).update(verificationData)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(this, "Verification submitted successfully!", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Error submitting verification", e);
                    Toast.makeText(this, "Failed to submit verification", Toast.LENGTH_SHORT).show();
                });
    }

    private void restartVerification() {
        capturedFrames.clear();
        currentStep = VerificationStep.FRONT;
        updateInstructionUI();
        updateProgressIndicators();
        resultsContainer.setVisibility(View.GONE);
        instructionsContainer.setVisibility(View.VISIBLE);
        faceDetected = false;
        countdownInProgress = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (faceDetector != null) {
            try {
                faceDetector.close();
            } catch (Exception e) {
                Log.e(TAG, "Error closing face detector", e);
            }
        }
        cameraExecutor.shutdown();
    }
}


