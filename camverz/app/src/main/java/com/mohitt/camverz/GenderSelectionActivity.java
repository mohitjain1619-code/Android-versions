package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

public class GenderSelectionActivity extends AppCompatActivity {

    private static final String TAG = "GenderSelection";
    private Button btnMale, btnFemale, btnNext;
    private String selectedGender = "";
    private String userName = "";
    private FirebaseFirestore db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gender);

        db = FirebaseFirestore.getInstance();
        userName = getIntent().getStringExtra("userName");

        btnMale = findViewById(R.id.btnMale);
        btnFemale = findViewById(R.id.btnFemale);
        btnNext = findViewById(R.id.btnNext);

        // Male selection
        btnMale.setOnClickListener(v -> {
            selectedGender = "male";
            updateButtonStates();
        });

        // Female selection
        btnFemale.setOnClickListener(v -> {
            selectedGender = "female";
            updateButtonStates();
        });

        // Continue to City
        btnNext.setOnClickListener(v -> {
            if (selectedGender.isEmpty()) {
                Toast.makeText(GenderSelectionActivity.this, "Please select a gender", Toast.LENGTH_SHORT).show();
                return;
            }

            Intent i = new Intent(GenderSelectionActivity.this, CityActivity.class);
            i.putExtra("userName", userName);
            i.putExtra("gender", selectedGender);
            startActivity(i);
        });
    }

    private void updateButtonStates() {
        if (selectedGender.equals("male")) {
            btnMale.setBackgroundColor(0xFF6200EE); // Purple
            btnFemale.setBackgroundColor(0xFF444444); // Dark
        } else if (selectedGender.equals("female")) {
            btnFemale.setBackgroundColor(0xFF6200EE); // Purple
            btnMale.setBackgroundColor(0xFF444444); // Dark
        }
    }
}
