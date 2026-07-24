package com.mohitt.camverz;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

public class InboxActivity extends BaseActivity {

    private RecyclerView inboxRecyclerView;
    private InboxAdapter inboxAdapter;
    private List<Conversation> conversationList;
    private TextView noMessagesText;
    private FrameLayout notificationLayout;
    private TextView notificationBadge;
    private FirebaseFirestore db;
    private String currentUserId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_inbox);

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
            // Already on Messages
        });
        findViewById(R.id.menu_profile_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, ProfileActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });

        db = FirebaseFirestore.getInstance();
        currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();

        inboxRecyclerView = findViewById(R.id.inboxRecyclerView);
        noMessagesText = findViewById(R.id.no_messages_text);
        notificationLayout = findViewById(R.id.notification_layout);
        notificationBadge = findViewById(R.id.notification_badge);
        inboxRecyclerView.setLayoutManager(new LinearLayoutManager(this));

        conversationList = new ArrayList<>();
        inboxAdapter = new InboxAdapter(this, conversationList);
        inboxRecyclerView.setAdapter(inboxAdapter);

        loadConversations();
        checkForUnreadNotifications();

        notificationLayout.setOnClickListener(v -> {
            Intent intent = new Intent(InboxActivity.this, NotificationActivity.class);
            startActivity(intent);
        });
    }

    private void loadConversations() {
        db.collection("inbox").document(currentUserId).collection("conversations")
                .orderBy("lastActivity", Query.Direction.DESCENDING)
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        noMessagesText.setVisibility(View.VISIBLE);
                        inboxRecyclerView.setVisibility(View.GONE);
                        return;
                    }

                    if (value == null || value.isEmpty()) {
                        noMessagesText.setVisibility(View.VISIBLE);
                        inboxRecyclerView.setVisibility(View.GONE);
                    } else {
                        noMessagesText.setVisibility(View.GONE);
                        inboxRecyclerView.setVisibility(View.VISIBLE);
                        conversationList.clear();
                        int unreadCount = 0;
                        for (QueryDocumentSnapshot doc : value) {
                            Conversation conversation = doc.toObject(Conversation.class);
                            conversationList.add(conversation);
                            if (conversation.isUnread()) {
                                unreadCount++;
                            }
                        }
                        inboxAdapter.notifyDataSetChanged();
                        updateMessageBadge(unreadCount);
                    }
                });
    }

    private void checkForUnreadNotifications() {
        db.collection("notifications")
                .whereEqualTo("targetUserId", currentUserId)
                .whereEqualTo("read", false)
                .addSnapshotListener((value, error) -> {
                    if (error != null || value == null || value.isEmpty()) {
                        updateNotificationBadge(0);
                    } else {
                        updateNotificationBadge(value.size());
                    }
                });
    }

    private void updateNotificationBadge(int count) {
        if (count > 0) {
            notificationBadge.setVisibility(View.VISIBLE);
            notificationBadge.setText(String.valueOf(count));
        } else {
            notificationBadge.setVisibility(View.GONE);
        }
    }

    private void updateMessageBadge(int count) {
        // This method is now empty, as the message badge is not on this screen.
    }
}
