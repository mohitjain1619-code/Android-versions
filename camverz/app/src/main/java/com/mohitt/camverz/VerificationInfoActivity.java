package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

public class VerificationInfoActivity extends BaseActivity {

    private static final String TAG = "VerificationInfo";
    private static final int VERIFICATION_REQUEST = 101;
    private TextView genderDisplay;
    private Button startVerificationButton;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private String userGender = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verification_info);

        genderDisplay = findViewById(R.id.gender_display);
        startVerificationButton = findViewById(R.id.start_verification_button);

        findViewById(R.id.back_button).setOnClickListener(v -> finish());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        fetchUserGender();

        startVerificationButton.setOnClickListener(v -> {
            Intent intent = new Intent(this, VerificationActivity.class);
            startActivityForResult(intent, VERIFICATION_REQUEST);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });
    }

    // ✅ Handle result from VerificationActivity - if verified, go back to profile
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VERIFICATION_REQUEST && resultCode == RESULT_OK) {
            // Verification successful - close this activity to return to profile
            setResult(RESULT_OK);
            finish();
        }
    }

    private void fetchUserGender() {
        String userId = mAuth.getCurrentUser().getUid();
        db.collection("users").document(userId).get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        userGender = documentSnapshot.getString("gender");
                        if (userGender != null && !userGender.isEmpty()) {
                            String displayGender = userGender.substring(0, 1).toUpperCase() + userGender.substring(1).toLowerCase();
                            genderDisplay.setText("Selected Gender: " + displayGender);
                        } else {
                            genderDisplay.setText("Gender not set");
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to fetch user gender", e);
                    Toast.makeText(this, "Failed to load your information", Toast.LENGTH_SHORT).show();
                });
    }
}
