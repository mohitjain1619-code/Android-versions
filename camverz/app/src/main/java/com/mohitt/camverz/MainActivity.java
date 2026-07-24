package com.mohitt.camverz;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.ImageView;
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

        setupAnimations();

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

    private void setupAnimations() {
        // Animate Floating Orbs
        animateOrb(findViewById(R.id.orb1), 20000);
        animateOrb(findViewById(R.id.orb2), 25000);
        animateOrb(findViewById(R.id.orb3), 18000);

        // Pulse Animation for Icon
        View pulseView = findViewById(R.id.icon_pulse);
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(pulseView, "scaleX", 1f, 1.2f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(pulseView, "scaleY", 1f, 1.2f);
        scaleX.setRepeatCount(ValueAnimator.INFINITE);
        scaleX.setRepeatMode(ValueAnimator.REVERSE);
        scaleY.setRepeatCount(ValueAnimator.INFINITE);
        scaleY.setRepeatMode(ValueAnimator.REVERSE);
        scaleX.setDuration(1500);
        scaleY.setDuration(1500);
        scaleX.start();
        scaleY.start();

        ObjectAnimator alpha = ObjectAnimator.ofFloat(pulseView, "alpha", 0.5f, 0f);
        alpha.setRepeatCount(ValueAnimator.INFINITE);
        alpha.setRepeatMode(ValueAnimator.RESTART);
        alpha.setDuration(1500);
        alpha.start();

        // Fade In Content
        View title = findViewById(R.id.app_title);
        View subtitle = findViewById(R.id.app_subtitle);
        View features = findViewById(R.id.features_container);
        View bottomContainer = findViewById(R.id.bottom_container);

        title.setAlpha(0f);
        subtitle.setAlpha(0f);
        features.setAlpha(0f);
        bottomContainer.setAlpha(0f);

        title.animate().alpha(1f).translationY(0).setDuration(800).setStartDelay(200).start();
        subtitle.animate().alpha(1f).translationY(0).setDuration(800).setStartDelay(400).start();
        features.animate().alpha(1f).translationY(0).setDuration(800).setStartDelay(600).start();
        bottomContainer.animate().alpha(1f).translationY(0).setDuration(800).setStartDelay(800).start();
    }

    private void animateOrb(View view, long duration) {
        ObjectAnimator animatorX = ObjectAnimator.ofFloat(view, "translationX", 0f, 50f, -50f, 0f);
        ObjectAnimator animatorY = ObjectAnimator.ofFloat(view, "translationY", 0f, -50f, 50f, 0f);
        
        animatorX.setDuration(duration);
        animatorY.setDuration(duration + 5000);
        
        animatorX.setRepeatCount(ValueAnimator.INFINITE);
        animatorY.setRepeatCount(ValueAnimator.INFINITE);
        
        animatorX.setInterpolator(new LinearInterpolator());
        animatorY.setInterpolator(new LinearInterpolator());
        
        animatorX.start();
        animatorY.start();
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
