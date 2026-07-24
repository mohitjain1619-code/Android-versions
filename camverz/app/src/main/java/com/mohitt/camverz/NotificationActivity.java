package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class NotificationActivity extends BaseActivity implements NotificationAdapter.OnNotificationInteractionListener {

    private RecyclerView notificationsRecyclerView;
    private NotificationAdapter notificationAdapter;
    private List<Notification> notificationList;
    private TextView noNotificationsText;
    private FirebaseFirestore db;
    private String currentUserId;
    private Set<String> readNotificationIds = new HashSet<>();
    private ListenerRegistration notificationListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notification);

        // Back button
        findViewById(R.id.back_button_container).setOnClickListener(v -> finish());

        // Floating Menu Buttons
        findViewById(R.id.menu_home_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_explore_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, FeedActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_messages_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, InboxActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_profile_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, ProfileActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });

        db = FirebaseFirestore.getInstance();
        currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();

        notificationsRecyclerView = findViewById(R.id.notificationsRecyclerView);
        noNotificationsText = findViewById(R.id.no_notifications_text);
        notificationsRecyclerView.setLayoutManager(new LinearLayoutManager(this));

        notificationList = new ArrayList<>();
        notificationAdapter = new NotificationAdapter(this, notificationList, this);
        notificationsRecyclerView.setAdapter(notificationAdapter);
    }

    @Override
    protected void onStart() {
        super.onStart();
        loadNotifications();
    }

    private void loadNotifications() {
        if (notificationListener != null) {
            notificationListener.remove();
        }
        
        // ⭐ FIX: Read from top-level notifications collection
        notificationListener = db.collection("notifications")
                .whereEqualTo("targetUserId", currentUserId)
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        noNotificationsText.setVisibility(View.VISIBLE);
                        notificationsRecyclerView.setVisibility(View.GONE);
                        return;
                    }

                    if (value == null || value.isEmpty()) {
                        noNotificationsText.setVisibility(View.VISIBLE);
                        notificationsRecyclerView.setVisibility(View.GONE);
                        notificationList.clear();
                        notificationAdapter.notifyDataSetChanged();
                    } else {
                        noNotificationsText.setVisibility(View.GONE);
                        notificationsRecyclerView.setVisibility(View.VISIBLE);
                        notificationList.clear();
                        for (QueryDocumentSnapshot doc : value) {
                            Notification notification = doc.toObject(Notification.class);
                            notificationList.add(notification);
                            if (!notification.isRead()) {
                                readNotificationIds.add(doc.getId());
                            }
                        }
                        notificationAdapter.notifyDataSetChanged();
                    }
                });
    }

    @Override
    protected void onStop() {
        super.onStop();
        markNotificationsAsRead();
        if (notificationListener != null) {
            notificationListener.remove();
            notificationListener = null;
        }
    }

    private void markNotificationsAsRead() {
        for (String docId : readNotificationIds) {
            db.collection("notifications").document(docId).update("read", true);
        }
        readNotificationIds.clear();
    }

    @Override
    public void onNotificationDelete(Notification notification) {
        db.collection("notifications").document(notification.getNotificationId())
                .delete()
                .addOnSuccessListener(aVoid -> {
                    notificationList.remove(notification);
                    notificationAdapter.notifyDataSetChanged();
                });
    }
}
