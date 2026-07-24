package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.widget.Button;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;
import java.util.HashMap;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "GoogleSignIn";
    private static final int RC_SIGN_IN = 9001;

    private GoogleSignInClient mGoogleSignInClient;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        FirebaseApp.initializeApp(/*context=*/ this);
        FirebaseAppCheck firebaseAppCheck = FirebaseAppCheck.getInstance();
        firebaseAppCheck.installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        // Check if already signed in and completed profile
        if (mAuth.getCurrentUser() != null) {
            Log.d(TAG, "User already signed in, checking profile completion...");
            checkProfileAndNavigate();
            return;
        }

        // Configure Google Sign-In
        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .build();

        mGoogleSignInClient = GoogleSignIn.getClient(this, gso);

        Button getStartedButton = findViewById(R.id.get_started_button);
        getStartedButton.setOnClickListener(v -> signInWithGoogle());
    }

    private void signInWithGoogle() {
        Intent signInIntent = mGoogleSignInClient.getSignInIntent();
        startActivityForResult(signInIntent, RC_SIGN_IN);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == RC_SIGN_IN) {
            Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
            try {
                GoogleSignInAccount account = task.getResult(ApiException.class);
                if (account != null) {
                    Log.d(TAG, "✅ Google Sign In successful");
                    firebaseAuthWithGoogle(account.getIdToken());
                }
            } catch (ApiException e) {
                Log.w(TAG, "❌ Google sign in failed", e);
                Toast.makeText(MainActivity.this, "Sign in failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void firebaseAuthWithGoogle(String idToken) {
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        mAuth.signInWithCredential(credential)
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful()) {
                        Log.d(TAG, "✅ Firebase authentication successful");
                        String uid = mAuth.getCurrentUser().getUid();
                        saveUserToFirestore(uid);
                        
                        Toast.makeText(MainActivity.this, "Sign in successful!", Toast.LENGTH_SHORT).show();
                        
                        // Navigate after 1.5 seconds
                        new Handler(getMainLooper()).postDelayed(() -> {
                            checkProfileAndNavigate();
                        }, 1500);
                    } else {
                        Log.w(TAG, "❌ Firebase auth failed", task.getException());
                        Toast.makeText(MainActivity.this, "Authentication failed", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void saveUserToFirestore(String uid) {
        db.collection("users").document(uid).get().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                if (!task.getResult().exists()) {
                    // New user - create document
                    Map<String, Object> user = new HashMap<>();
                    user.put("uid", uid);
                    user.put("name", mAuth.getCurrentUser().getDisplayName());
                    user.put("email", mAuth.getCurrentUser().getEmail());
                    user.put("photoUrl", mAuth.getCurrentUser().getPhotoUrl() != null ? 
                            mAuth.getCurrentUser().getPhotoUrl().toString() : "");
                    user.put("gender", ""); // Empty until gender is selected
                    user.put("verified", false);
                    user.put("createdAt", System.currentTimeMillis());

                    db.collection("users").document(uid).set(user)
                            .addOnSuccessListener(aVoid -> Log.d(TAG, "✓ User saved to Firestore"))
                            .addOnFailureListener(e -> Log.w(TAG, "Error saving user", e));
                } else {
                    Log.d(TAG, "✓ User already exists in Firestore");
                }
            }
        });
    }

    // ⭐ NEW: Check if user has completed profile (gender selected)
    private void checkProfileAndNavigate() {
        String uid = mAuth.getCurrentUser().getUid();
        db.collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        String gender = doc.getString("gender");
                        String city = doc.getString("city");
                        String dob = doc.getString("dob");
                        
                        // If all profile fields are filled, go to MainScreen
                        if (gender != null && !gender.isEmpty() && 
                            city != null && !city.isEmpty() && 
                            dob != null && !dob.isEmpty()) {
                            goToMainScreen();
                        } else {
                            // Profile incomplete, go to Name screen
                            goToNameScreen();
                        }
                    } else {
                        // User doc doesn't exist (shouldn't happen)
                        goToNameScreen();
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Error checking profile: " + e.getMessage());
                    Toast.makeText(MainActivity.this, "Error loading profile", Toast.LENGTH_SHORT).show();
                });
    }

    private void goToNameScreen() {
        Intent intent = new Intent(MainActivity.this, NameActivity.class);
        startActivity(intent);
        finish();
    }

    private void goToMainScreen() {
        Intent intent = new Intent(MainActivity.this, MainScreenActivity.class);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }
}
