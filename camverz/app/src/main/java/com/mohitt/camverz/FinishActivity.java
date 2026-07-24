package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.MotionEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class FinishActivity extends BaseActivity {

    private static final String TAG = "FinishActivity";
    EditText finalName;
    TextView finalGender, finalCity, finalDob;
    Button btnStart;
    RelativeLayout rootLayout;

    private String userName, gender, city, dob;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_finish);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        rootLayout = findViewById(R.id.rootLayout);
        finalName = findViewById(R.id.finalName);
        finalGender = findViewById(R.id.finalGender);
        finalCity = findViewById(R.id.finalCity);
        finalDob = findViewById(R.id.finalDob);
        btnStart = findViewById(R.id.btnStartUsing);

        // Receive data from previous screens
        userName = getIntent().getStringExtra("userName");
        gender = getIntent().getStringExtra("gender");
        city = getIntent().getStringExtra("city");
        dob = getIntent().getStringExtra("dob");

        // Display on screen
        finalName.setText(userName);
        finalGender.setText("Gender: " + (gender != null ? capitalizeFirst(gender) : "N/A"));
        finalCity.setText("City: " + (city != null ? city : "N/A"));
        finalDob.setText("Birthday: " + (dob != null ? dob : "N/A"));

        btnStart.setOnClickListener(v -> saveProfileAndGoToHome());

        // Close keyboard when clicking outside EditText
        rootLayout.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                if (finalName.isFocused()) {
                    hideKeyboard();
                    finalName.clearFocus();
                }
            }
            return false;
        });

        // Auto-hide keyboard when done editing
        finalName.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                hideKeyboard();
            }
        });
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && finalName != null) {
            imm.hideSoftInputFromWindow(finalName.getWindowToken(), 0);
        }
    }

    private void saveProfileAndGoToHome() {
        String uid = mAuth.getCurrentUser().getUid();
        String customId = uid.substring(0, 8);

        String name = finalName.getText().toString().trim();
        if (TextUtils.isEmpty(name)) {
            finalName.setError("Please enter your name");
            return;
        }

        Map<String, Object> profileUpdate = new HashMap<>();
        profileUpdate.put("name", name);
        profileUpdate.put("gender", gender);
        profileUpdate.put("city", city);
        profileUpdate.put("dob", dob);
        profileUpdate.put("avatar", "av1");
        profileUpdate.put("customId", customId);
        profileUpdate.put("followers", new ArrayList<String>());
        profileUpdate.put("following", new ArrayList<String>());

        db.collection("users").document(uid).set(profileUpdate, SetOptions.merge())
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "✅ Profile saved to Firestore");
                    Toast.makeText(FinishActivity.this, "Profile complete!", Toast.LENGTH_SHORT).show();
                    goToMainScreen();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "❌ Error saving profile: " + e.getMessage());
                    Toast.makeText(FinishActivity.this, "Error saving profile", Toast.LENGTH_SHORT).show();
                });
    }

    private void goToMainScreen() {
        Intent i = new Intent(FinishActivity.this, MainScreenActivity.class);
        startActivity(i);
        finish();
    }

    private String capitalizeFirst(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
}
