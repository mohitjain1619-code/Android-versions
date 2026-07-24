package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class CityActivity extends AppCompatActivity {

    EditText cityInput;
    Button btnContinue;
    TextView backBtn;

    String userName, gender;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_city);

        cityInput = findViewById(R.id.cityInput);
        btnContinue = findViewById(R.id.btnContinueCity);
        backBtn = findViewById(R.id.backBtnCity);

        userName = getIntent().getStringExtra("userName");
        gender = getIntent().getStringExtra("gender");

        backBtn.setOnClickListener(v -> finish());

        btnContinue.setOnClickListener(v -> {
            String city = cityInput.getText().toString().trim();
            if (city.isEmpty()) {
                cityInput.setError("Enter your city");
                return;
            }

            Intent i = new Intent(CityActivity.this, BirthdayActivity.class);
            i.putExtra("userName", userName);
            i.putExtra("gender", gender);
            i.putExtra("city", city);
            startActivity(i);
        });
    }
}
