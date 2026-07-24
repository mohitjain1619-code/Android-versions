package com.mohitt.camverz;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class CreatePostActivity extends AppCompatActivity {

    private static final String TAG = "CreatePostActivity";
    private static final int PICK_IMAGE_REQUEST = 1;
    private static final int REQUEST_RECORD_AUDIO_PERMISSION = 200;

    private EditText postText;
    private ImageView postVoiceButton, postImageButton;
    private Button postButton;
    private RadioGroup categoryGroup;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private FirebaseStorage storage;

    private Uri imageUri;
    private Uri voiceUri;

    private MediaRecorder mediaRecorder;
    private boolean isRecording = false;
    private String voiceFileName = null;
    private boolean isPosting = false; // Prevent double posting

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_create_post);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        storage = FirebaseStorage.getInstance();

        postText = findViewById(R.id.post_text);
        postVoiceButton = findViewById(R.id.post_voice_button);
        postImageButton = findViewById(R.id.post_image_button);
        postButton = findViewById(R.id.post_button);
        categoryGroup = findViewById(R.id.category_group);

        postImageButton.setOnClickListener(v -> openFileChooser());

        postVoiceButton.setOnClickListener(v -> {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO_PERMISSION);
            } else {
                toggleRecording();
            }
        });

        postButton.setOnClickListener(v -> {
            if (!isPosting) {
                checkCooldownAndUpload();
            }
        });
    }

    private void openFileChooser() {
        Intent intent = new Intent();
        intent.setType("image/*");
        intent.setAction(Intent.ACTION_GET_CONTENT);
        startActivityForResult(intent, PICK_IMAGE_REQUEST);
    }

    private void toggleRecording() {
        if (isRecording) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    private void startRecording() {
        voiceFileName = getExternalCacheDir().getAbsolutePath();
        voiceFileName += "/audiorecord.3gp";

        mediaRecorder = new MediaRecorder();
        mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
        mediaRecorder.setOutputFile(voiceFileName);
        mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);

        try {
            mediaRecorder.prepare();
            mediaRecorder.start();
            isRecording = true;
            postVoiceButton.setImageResource(R.drawable.ic_stop);
            Toast.makeText(this, "Recording started", Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Log.e(TAG, "startRecording failed", e);
        }
    }

    private void stopRecording() {
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (RuntimeException stopException) {
                // handle cleanup here
            }
            mediaRecorder.release();
            mediaRecorder = null;
        }
        isRecording = false;
        voiceUri = Uri.fromFile(new File(voiceFileName));
        postVoiceButton.setImageResource(R.drawable.ic_mic);
        Toast.makeText(this, "Recording stopped", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_RECORD_AUDIO_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                toggleRecording();
            } else {
                Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_IMAGE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null) {
            imageUri = data.getData();
            postImageButton.setImageURI(imageUri);
        }
    }

    private void checkCooldownAndUpload() {
        isPosting = true;
        postButton.setEnabled(false); // Disable button immediately

        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            isPosting = false;
            postButton.setEnabled(true);
            return;
        }
        String userId = currentUser.getUid();

        long twoHoursAgo = new Date().getTime() - 2 * 60 * 60 * 1000;

        if (imageUri != null || voiceUri != null) {
            db.collection("posts")
                    .whereEqualTo("userId", userId)
                    .whereGreaterThan("timestamp", twoHoursAgo)
                    .whereIn("type", java.util.Arrays.asList("image", "voice"))
                    .get()
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            if (task.getResult().isEmpty()) {
                                fetchUserAndUpload();
                            } else {
                                new AlertDialog.Builder(this)
                                    .setTitle("Cooldown Period")
                                    .setMessage("You can only post one image or voice message every 2 hours.")
                                    .setPositiveButton(android.R.string.ok, null)
                                    .show();
                                isPosting = false;
                                postButton.setEnabled(true);
                            }
                        } else {
                            Toast.makeText(CreatePostActivity.this, "Failed to check post history", Toast.LENGTH_SHORT).show();
                            isPosting = false;
                            postButton.setEnabled(true);
                        }
                    });
        } else {
            fetchUserAndUpload();
        }
    }

    private void fetchUserAndUpload() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            isPosting = false;
            postButton.setEnabled(true);
            return;
        }
        String userId = currentUser.getUid();

        db.collection("users").document(userId).get().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                DocumentSnapshot document = task.getResult();
                if (document.exists()) {
                    String userName = document.getString("name");
                    String userAvatar = document.getString("profileImageUrl");
                    uploadPost(userName, userAvatar);
                } else {
                    Toast.makeText(this, "User data not found.", Toast.LENGTH_SHORT).show();
                    isPosting = false;
                    postButton.setEnabled(true);
                }
            } else {
                Log.d(TAG, "get failed with ", task.getException());
                Toast.makeText(this, "Failed to get user data.", Toast.LENGTH_SHORT).show();
                isPosting = false;
                postButton.setEnabled(true);
            }
        });
    }


    private void uploadPost(String userName, String userAvatar) {
        String text = postText.getText().toString().trim();
        int selectedCategoryId = categoryGroup.getCheckedRadioButtonId();

        if (text.isEmpty() && imageUri == null && voiceUri == null) {
            Toast.makeText(this, "Please enter text, select an image, or record a voice message", Toast.LENGTH_SHORT).show();
            isPosting = false;
            postButton.setEnabled(true);
            return;
        }

        if (selectedCategoryId == -1) {
            new AlertDialog.Builder(this)
                .setTitle("Category Required")
                .setMessage("Please select a category for your post.")
                .setPositiveButton(android.R.string.ok, null)
                .setIcon(android.R.drawable.ic_dialog_alert)
                .show();
            isPosting = false;
            postButton.setEnabled(true);
            return;
        }

        RadioButton selectedCategory = findViewById(selectedCategoryId);
        String category = selectedCategory.getText().toString().toLowerCase();

        String userId = mAuth.getCurrentUser().getUid();
        long now = new Date().getTime();
        long expiry = now + 2 * 60 * 60 * 1000; // 2 hours from now

        Map<String, Object> post = new HashMap<>();
        post.put("userId", userId);
        post.put("username", userName);
        post.put("profileImageUrl", userAvatar);
        post.put("timestamp", now);
        post.put("category", category);
        post.put("expiryTimestamp", expiry);
        post.put("text", text);

        if (imageUri != null) {
            final String filePath = "posts/" + userId + "/" + now;
            StorageReference storageRef = storage.getReference().child(filePath);
            storageRef.putFile(imageUri).addOnSuccessListener(taskSnapshot -> {
                storageRef.getDownloadUrl().addOnSuccessListener(uri -> {
                    post.put("imageUrl", uri.toString());
                    post.put("type", "image");
                    post.put("storagePath", filePath);
                    savePostToFirestore(post);
                });
            }).addOnFailureListener(e -> {
                Toast.makeText(CreatePostActivity.this, "Failed to upload image", Toast.LENGTH_SHORT).show();
                isPosting = false;
                postButton.setEnabled(true);
            });
        } else if (voiceUri != null) {
            final String filePath = "posts/" + userId + "/" + now;
            StorageReference storageRef = storage.getReference().child(filePath);
            storageRef.putFile(voiceUri).addOnSuccessListener(taskSnapshot -> {
                storageRef.getDownloadUrl().addOnSuccessListener(uri -> {
                    post.put("voiceUrl", uri.toString());
                    post.put("type", "voice");
                    post.put("storagePath", filePath);
                    savePostToFirestore(post);
                });
            }).addOnFailureListener(e -> {
                Toast.makeText(CreatePostActivity.this, "Failed to upload voice message", Toast.LENGTH_SHORT).show();
                isPosting = false;
                postButton.setEnabled(true);
            });
        } else {
            post.put("type", "text");
            // storagePath not needed
            savePostToFirestore(post);
        }
    }

    private void savePostToFirestore(Map<String, Object> post) {
        db.collection("posts").add(post).addOnSuccessListener(documentReference -> {
            documentReference.update("postId", documentReference.getId());
            Toast.makeText(CreatePostActivity.this, "Post uploaded", Toast.LENGTH_SHORT).show();
            finish();
        }).addOnFailureListener(e -> {
            Toast.makeText(CreatePostActivity.this, "Failed to upload post", Toast.LENGTH_SHORT).show();
            isPosting = false;
            postButton.setEnabled(true);
        });
    }
}
