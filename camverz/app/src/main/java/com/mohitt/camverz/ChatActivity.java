package com.mohitt.camverz;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class ChatActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private MessageAdapter messageAdapter;
    private List<Message> messages;
    private EditText messageEditText;
    private Button sendButton;
    private FirebaseFirestore db;
    private String currentUserId;
    private String receiverId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        db = FirebaseFirestore.getInstance();
        currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        receiverId = getIntent().getStringExtra("userId");

        recyclerView = findViewById(R.id.chat_recycler_view);
        recyclerView.setHasFixedSize(true);
        LinearLayoutManager linearLayoutManager = new LinearLayoutManager(getApplicationContext());
        linearLayoutManager.setStackFromEnd(true);
        recyclerView.setLayoutManager(linearLayoutManager);

        messageEditText = findViewById(R.id.message_edit_text);
        sendButton = findViewById(R.id.send_button);

        sendButton.setOnClickListener(v -> {
            String msg = messageEditText.getText().toString();
            if (!msg.equals("")) {
                sendMessage(currentUserId, receiverId, msg);
            }
            messageEditText.setText("");
        });

        readMessages(currentUserId, receiverId);
    }

    private void sendMessage(String sender, String receiver, String message) {
        Message chatMessage = new Message(sender, receiver, message, new Date().getTime());
        db.collection("chats").add(chatMessage);
    }

    private void readMessages(String myId, String userId) {
        messages = new ArrayList<>();
        messageAdapter = new MessageAdapter(ChatActivity.this, messages);
        recyclerView.setAdapter(messageAdapter);

        db.collection("chats").orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        Toast.makeText(this, "Failed to load messages", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    for (DocumentChange dc : value.getDocumentChanges()) {
                        if (dc.getType() == DocumentChange.Type.ADDED) {
                            Message message = dc.getDocument().toObject(Message.class);
                            if (message.getReceiverId().equals(myId) && message.getSenderId().equals(userId) ||
                                    message.getReceiverId().equals(userId) && message.getSenderId().equals(myId)) {
                                messages.add(message);
                            }
                        }
                    }
                    messageAdapter.notifyDataSetChanged();
                    recyclerView.scrollToPosition(messages.size() - 1);
                });
    }
}
