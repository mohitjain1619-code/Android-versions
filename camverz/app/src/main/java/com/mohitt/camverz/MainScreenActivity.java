package com.mohitt.camverz;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.MenuItem;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import org.json.JSONException;
import org.json.JSONObject;
import io.socket.client.Socket;

public class MainScreenActivity extends AppCompatActivity {

    private static final String TAG = "MainScreen";
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private Socket socket;
    private LinearLayout cardGay, cardLesbian, cardStraight;
    private String userGender = "";
    private ImageView menuIcon;

    private FrameLayout videoNav, profileNav, imageNav, messageNav;
    private ImageView iconVideo, iconProfile, iconImage, iconMessage;
    private TextView messageBadge;
    private ListenerRegistration unreadListener;
    private String currentUserId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_screen);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        socket = SocketManager.getInstance();
        
        if (mAuth.getCurrentUser() != null) {
            currentUserId = mAuth.getCurrentUser().getUid();
            // Register current user on socket for private calls
            try {
                JSONObject obj = new JSONObject();
                obj.put("uid", currentUserId);
                socket.emit("register-user", obj);
            } catch (JSONException e) { e.printStackTrace(); }
        }

        cardGay = findViewById(R.id.cardGay);
        cardLesbian = findViewById(R.id.cardLesbian);
        cardStraight = findViewById(R.id.cardStraight);
        menuIcon = findViewById(R.id.menu_icon);

        videoNav = findViewById(R.id.nav_video);
        profileNav = findViewById(R.id.nav_profile);
        imageNav = findViewById(R.id.nav_image);
        messageNav = findViewById(R.id.nav_message);
        iconVideo = findViewById(R.id.icon_video);
        iconProfile = findViewById(R.id.icon_profile);
        iconImage = findViewById(R.id.icon_image);
        iconMessage = findViewById(R.id.icon_message);
        messageBadge = findViewById(R.id.message_badge);

        setupSocketListeners();
        loadUserGender();
        listenForUnreadMessages();

        Animation pop = AnimationUtils.loadAnimation(this, R.anim.icon_pop);

        videoNav.setOnClickListener(v -> {
            iconVideo.startAnimation(pop);
            // Already on this screen, no navigation needed.
        });

        imageNav.setOnClickListener(v -> {
            iconImage.startAnimation(pop);
            Intent intent = new Intent(this, FeedActivity.class);
            startActivity(intent);
        });

        messageNav.setOnClickListener(v -> {
            iconMessage.startAnimation(pop);
            Intent intent = new Intent(this, InboxActivity.class);
            startActivity(intent);
        });

        profileNav.setOnClickListener(v -> {
            iconProfile.startAnimation(pop);

            // Set active for immediate feedback before navigating
            iconProfile.setColorFilter(Color.WHITE);
            iconVideo.setColorFilter(Color.parseColor("#AAAAAA"));
            iconImage.setColorFilter(Color.parseColor("#AAAAAA"));

            Intent i = new Intent(this, ProfileActivity.class);
            i.putExtra("userId", FirebaseAuth.getInstance().getCurrentUser().getUid());
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        menuIcon.setOnClickListener(this::showPopupMenu);

        cardGay.setOnClickListener(v -> {
            if (!userGender.equals("male")) {
                Toast.makeText(MainScreenActivity.this, "Only males can join Gay section", Toast.LENGTH_SHORT).show();
                return;
            }
            goToConnecting("gay");
        });
        cardLesbian.setOnClickListener(v -> {
            if (!userGender.equals("female")) {
                Toast.makeText(MainScreenActivity.this, "Only females can join Lesbian section", Toast.LENGTH_SHORT).show();
                return;
            }
            goToConnecting("lesbian");
        });
        cardStraight.setOnClickListener(v -> goToConnecting("straight"));
    }

    private void showPopupMenu(View view) {
        Context wrapper = new ContextThemeWrapper(this, R.style.CustomPopupStyle);
        PopupMenu popup = new PopupMenu(wrapper, view);
        popup.getMenuInflater().inflate(R.menu.top_menu, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_logout) {
                logout();
                return true;
            }
            return false;
        });
        popup.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // This is called when the activity comes to the foreground, including returning from another activity.
        // We reset the icon state here to ensure the Video tab is always active on this screen.
        iconVideo.setColorFilter(Color.WHITE);
        iconProfile.setColorFilter(Color.parseColor("#AAAAAA"));
        iconImage.setColorFilter(Color.parseColor("#AAAAAA"));
        iconMessage.setColorFilter(Color.parseColor("#AAAAAA"));
        
        // Ensure user is registered on socket
        if (mAuth.getCurrentUser() != null) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("uid", mAuth.getCurrentUser().getUid());
                socket.emit("register-user", obj);
            } catch (JSONException e) { e.printStackTrace(); }
        }
    }

    private void listenForUnreadMessages() {
        if (mAuth.getCurrentUser() == null) return;
        String currentUserId = mAuth.getCurrentUser().getUid();
        unreadListener = db.collection("inbox").document(currentUserId).collection("conversations")
                .whereEqualTo("unread", true)
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        Log.w(TAG, "Listen failed.", error);
                        return;
                    }

                    if (value != null) {
                        int unreadCount = value.size();
                        runOnUiThread(() -> updateUnreadMessagesCount(unreadCount));
                    } else {
                        runOnUiThread(() -> updateUnreadMessagesCount(0));
                    }
                });
    }

    private void updateUnreadMessagesCount(int count) {
        if (messageBadge != null) {
            if (count > 0) {
                messageBadge.setText(String.valueOf(count));
                messageBadge.setVisibility(View.VISIBLE);
            } else {
                messageBadge.setVisibility(View.GONE);
            }
        }
    }

    private void setupSocketListeners() {
        socket.on("match-found", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String peerId = data.getString("peerId");
                Log.d(TAG, "Matched with: " + peerId);
                runOnUiThread(() -> {
                    Toast.makeText(MainScreenActivity.this, "Matched with: " + peerId, Toast.LENGTH_SHORT).show();
                });
            } catch (JSONException e) {
                Log.e(TAG, "Error parsing match-found", e);
            }
        });
        
        // Listener for incoming private calls
        socket.on("incoming-private-call", args -> {
            try {
                JSONObject data = (JSONObject) args[0];
                String callerId = data.getString("callerId");
                String callerName = data.optString("callerName", "Unknown");
                String callerAvatar = data.optString("callerAvatar", "");
                boolean isVideo = data.optBoolean("isVideo", true);
                String roomName = data.getString("room");

                runOnUiThread(() -> {
                    // Start ChatCallActivity as Receiver
                    Intent intent = new Intent(MainScreenActivity.this, ChatCallActivity.class);
                    intent.putExtra("targetUserId", callerId);
                    intent.putExtra("targetUserName", callerName);
                    intent.putExtra("targetUserAvatar", callerAvatar);
                    intent.putExtra("isVideoCall", isVideo);
                    intent.putExtra("isCaller", false); // I am the receiver
                    intent.putExtra("roomName", roomName);
                    startActivity(intent);
                });
            } catch (JSONException e) {
                Log.e(TAG, "Error handling incoming-private-call", e);
            }
        });
    }

    private void logout() {
        mAuth.signOut();
        socket.disconnect();
        Intent intent = new Intent(MainScreenActivity.this, LoginActivity.class);
        startActivity(intent);
        finish();
    }

    private void loadUserGender() {
        if (mAuth.getCurrentUser() == null) return;
        String uid = mAuth.getCurrentUser().getUid();
        db.collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        userGender = doc.getString("gender");
                    }
                });
    }

    private void goToConnecting(String category) {
        Intent intent = new Intent(MainScreenActivity.this, ConnectingActivity.class);
        intent.putExtra("category", category);
        startActivity(intent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Do not disconnect socket here to keep background listening potentially active
        // But if you want to be clean:
        // if (socket != null && socket.connected()) {
        //     socket.disconnect();
        // }
        // For private calls to work while app is open, we need socket connected.
        // It's usually better to manage socket lifecycle in Application class or a singleton manager.
        // Since we are using SocketManager singleton, connection persists.
        
        // However, we should remove specific listeners to avoid memory leaks if activity is destroyed
        socket.off("match-found");
        socket.off("incoming-private-call");
        
        if (unreadListener != null) {
            unreadListener.remove();
        }
    }
}
