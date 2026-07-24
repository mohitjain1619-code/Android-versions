package com.mohitt.camverz;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

public class CityActivity extends AppCompatActivity {

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1;

    private FusedLocationProviderClient fusedLocationClient;
    private Button btnContinue;
    private TextView backBtn, tvCity, tvCountry;

    private String userName, gender, city, country;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_city);

        btnContinue = findViewById(R.id.btnContinueCity);
        backBtn = findViewById(R.id.backBtnCity);
        tvCity = findViewById(R.id.tvCity);
        tvCountry = findViewById(R.id.tvCountry);

        userName = getIntent().getStringExtra("userName");
        gender = getIntent().getStringExtra("gender");

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        backBtn.setOnClickListener(v -> finish());

        btnContinue.setOnClickListener(v -> {
            if (city != null && !city.isEmpty() && country != null && !country.isEmpty()) {
                Intent i = new Intent(CityActivity.this, BirthdayActivity.class);
                i.putExtra("userName", userName);
                i.putExtra("gender", gender);
                i.putExtra("city", city);
                i.putExtra("country", country);
                startActivity(i);
            } else {
                Toast.makeText(this, "Detecting location...", Toast.LENGTH_SHORT).show();
            }
        });

        requestLocationPermission();
    }

    private void requestLocationPermission() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
        } else {
            getLastKnownLocation();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && (grantResults[0] == PackageManager.PERMISSION_GRANTED || grantResults[1] == PackageManager.PERMISSION_GRANTED)) {
                getLastKnownLocation();
            } else {
                Toast.makeText(this, "Location permission is required to detect your city and country.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void getLastKnownLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
                if (location != null) {
                    getCityAndCountry(location);
                }
            });
        }
    }

    private void getCityAndCountry(Location location) {
        Geocoder geocoder = new Geocoder(this, Locale.getDefault());
        try {
            List<Address> addresses = geocoder.getFromLocation(location.getLatitude(), location.getLongitude(), 1);
            if (addresses != null && !addresses.isEmpty()) {
                Address address = addresses.get(0);
                city = address.getLocality();
                country = address.getCountryName();

                tvCity.setText(city);
                tvCountry.setText(country);
            } else {
                Toast.makeText(this, "Could not detect location. Please try again.", Toast.LENGTH_SHORT).show();
            }
        } catch (IOException e) {
            e.printStackTrace();
            Toast.makeText(this, "Could not detect location. Please check your network connection.", Toast.LENGTH_SHORT).show();
        }
    }
}
