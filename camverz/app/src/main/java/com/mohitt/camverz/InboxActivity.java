package com.mohitt.camverz;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

public class InboxActivity extends AppCompatActivity {

    private RecyclerView inboxRecyclerView;
    private InboxAdapter inboxAdapter;
    private List<Conversation> conversationList;
    private TextView noMessagesText;
    private ImageView notificationBell;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_inbox);

        inboxRecyclerView = findViewById(R.id.inboxRecyclerView);
        noMessagesText = findViewById(R.id.no_messages_text);
        notificationBell = findViewById(R.id.notification_bell);
        inboxRecyclerView.setLayoutManager(new LinearLayoutManager(this));

        conversationList = new ArrayList<>();
        // TODO: Load real conversations from your data source

        if (conversationList.isEmpty()) {
            noMessagesText.setVisibility(View.VISIBLE);
            inboxRecyclerView.setVisibility(View.GONE);
        } else {
            noMessagesText.setVisibility(View.GONE);
            inboxRecyclerView.setVisibility(View.VISIBLE);
        }

        inboxAdapter = new InboxAdapter(this, conversationList);
        inboxRecyclerView.setAdapter(inboxAdapter);

        notificationBell.setOnClickListener(v -> {
            Intent intent = new Intent(InboxActivity.this, NotificationActivity.class);
            startActivity(intent);
        });
    }
}
