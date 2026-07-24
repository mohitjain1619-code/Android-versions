package com.mohitt.camverz;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Calendar;

public class BirthdayActivity extends AppCompatActivity {

    EditText birthdayInput;
    Button btnContinue;
    TextView backBtn;

    String userName, gender, city;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_birthday);

        birthdayInput = findViewById(R.id.birthdayInput);
        btnContinue = findViewById(R.id.btnContinueBirthday);
        backBtn = findViewById(R.id.backBtnBirthday);

        userName = getIntent().getStringExtra("userName");
        gender = getIntent().getStringExtra("gender");
        city = getIntent().getStringExtra("city");

        backBtn.setOnClickListener(v -> finish());

        birthdayInput.setOnClickListener(v -> openDatePicker());

        btnContinue.setOnClickListener(v -> {
            String dob = birthdayInput.getText().toString().trim();
            if (dob.isEmpty()) {
                birthdayInput.setError("Select your birth date");
                return;
            }

            Intent i = new Intent(BirthdayActivity.this, FinishActivity.class);
            i.putExtra("userName", userName);
            i.putExtra("gender", gender);
            i.putExtra("city", city);
            i.putExtra("dob", dob);
            startActivity(i);
        });
    }

    private void openDatePicker() {
        Calendar cal = Calendar.getInstance();

        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (DatePicker view, int year, int month, int day) -> {
                    String selected = day + "/" + (month + 1) + "/" + year;
                    birthdayInput.setText(selected);
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );

        dialog.show();
    }
}
