package com.mohitt.camverz;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.hdodenhof.circleimageview.CircleImageView;

public class ChatActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private ChatAdapter chatAdapter;
    private List<Message> messages;
    private EditText messageEditText;
    private Button sendButton;
    private FirebaseFirestore db;
    private String currentUserId;
    private String receiverId;
    private String receiverName;
    private String receiverAvatar;
    private String currentUserName;
    private String currentUserAvatar;
    private String chatId;
    private boolean isBlocked = false;
    private boolean isBlockedByOther = false;
    private ListenerRegistration blockListener1, blockListener2, chatListener;
    private boolean isReceiverDeleted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        db = FirebaseFirestore.getInstance();
        currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        receiverId = getIntent().getStringExtra("userId");
        receiverName = getIntent().getStringExtra("userName");
        receiverAvatar = getIntent().getStringExtra("userAvatar");

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        CircleImageView toolbarAvatar = findViewById(R.id.toolbar_avatar);
        TextView toolbarUsername = findViewById(R.id.toolbar_username);
        
        ImageView videoCallBtn = findViewById(R.id.video_call_button);
        ImageView voiceCallBtn = findViewById(R.id.voice_call_button);

        toolbarUsername.setText(receiverName);
        if (receiverAvatar != null && !receiverAvatar.isEmpty()) {
            int avatarResId = getResources().getIdentifier(receiverAvatar, "drawable", getPackageName());
            if (avatarResId != 0) {
                Glide.with(this).load(avatarResId).placeholder(R.drawable.ic_user_placeholder).into(toolbarAvatar);
            } else {
                Glide.with(this).load(R.drawable.ic_user_placeholder).into(toolbarAvatar);
            }
        } else {
            toolbarAvatar.setImageResource(R.drawable.ic_user_placeholder);
        }

        View.OnClickListener profileListener = v -> {
            Intent intent = new Intent(ChatActivity.this, ProfileActivity.class);
            intent.putExtra("userId", receiverId);
            startActivity(intent);
        };
        toolbarAvatar.setOnClickListener(profileListener);
        toolbarUsername.setOnClickListener(profileListener);

        db.collection("users").document(currentUserId).get().addOnSuccessListener(documentSnapshot -> {
            if (documentSnapshot.exists()) {
                currentUserName = documentSnapshot.getString("name");
                currentUserAvatar = documentSnapshot.getString("avatar");
            }
        });
        
        videoCallBtn.setOnClickListener(v -> initiateCall(true));
        voiceCallBtn.setOnClickListener(v -> initiateCall(false));

        recyclerView = findViewById(R.id.chat_recycler_view);
        recyclerView.setHasFixedSize(true);
        LinearLayoutManager linearLayoutManager = new LinearLayoutManager(getApplicationContext());
        linearLayoutManager.setStackFromEnd(true);
        recyclerView.setLayoutManager(linearLayoutManager);

        messageEditText = findViewById(R.id.message_edit_text);
        sendButton = findViewById(R.id.send_button);

        sendButton.setOnClickListener(v -> {
            if (isReceiverDeleted) {
                showUserDeletedDialog();
                return;
            }
            if (isBlocked) {
                showBlockedDialog("You have blocked this user. Unblock them to send messages.");
                return;
            }
            if (isBlockedByOther) {
                showBlockedDialog("You cannot send messages because this user has blocked you.");
                return;
            }
            
            String msg = messageEditText.getText().toString();
            if (!msg.equals("")) {
                sendMessage(currentUserId, receiverId, msg);
            }
            messageEditText.setText("");
        });

        chatId = generateChatId(currentUserId, receiverId);

        readMessages(currentUserId, receiverId);
        markAsRead();
        checkBlockStatus();
        checkIfReceiverExists();
    }
    
    private void checkIfReceiverExists() {
        db.collection("users").document(receiverId).get().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                if (!task.getResult().exists()) {
                    isReceiverDeleted = true;
                }
            }
        });
    }

    private void showUserDeletedDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_user_deleted, null);
        builder.setView(dialogView);
        
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        
        Button btnOk = dialogView.findViewById(R.id.btn_ok);
        btnOk.setOnClickListener(v -> dialog.dismiss());
        
        dialog.show();
    }
    
    private void checkBlockStatus() {
        if (currentUserId == null) return;
        
        blockListener1 = db.collection("users").document(currentUserId).collection("blocked_users").document(receiverId)
                .addSnapshotListener((doc, e) -> {
                    if (doc != null && doc.exists()) {
                        isBlocked = true;
                    } else {
                        isBlocked = false;
                    }
                });

        blockListener2 = db.collection("users").document(receiverId).collection("blocked_users").document(currentUserId)
                .addSnapshotListener((doc, e) -> {
                    if (doc != null && doc.exists()) {
                        isBlockedByOther = true;
                    } else {
                        isBlockedByOther = false;
                    }
                });
    }

    private void showBlockedDialog(String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_user_blocked, null);
        builder.setView(dialogView);
        
        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        
        TextView msgView = dialogView.findViewById(R.id.messageBlocked);
        if (msgView != null) {
            msgView.setText(message);
        }
        
        Button btnOk = dialogView.findViewById(R.id.btn_ok);
        btnOk.setOnClickListener(v -> dialog.dismiss());
        
        dialog.show();
    }
    
    private void initiateCall(boolean isVideo) {
        if (isReceiverDeleted) {
            showUserDeletedDialog();
            return;
        }
        if (isBlocked) {
            showBlockedDialog("You have blocked this user. Unblock them to make calls.");
            return;
        }
        if (isBlockedByOther) {
            showBlockedDialog("You cannot call this user because they have blocked you.");
            return;
        }
    
        Intent intent = new Intent(ChatActivity.this, ChatCallActivity.class);
        intent.putExtra("targetUserId", receiverId);
        intent.putExtra("targetUserName", receiverName);
        intent.putExtra("targetUserAvatar", receiverAvatar);
        intent.putExtra("isVideoCall", isVideo);
        intent.putExtra("isCaller", true);
        startActivity(intent);
    }

    private void deleteEntireChat() {
        db.collection("inbox").document(currentUserId).collection("conversations").document(receiverId)
                .delete()
                .addOnSuccessListener(aVoid -> {
                    db.collection("chats").document(chatId).collection("messages")
                        .get()
                        .addOnSuccessListener(querySnapshot -> {
                            for (DocumentChange dc : querySnapshot.getDocumentChanges()) {
                                Message msg = dc.getDocument().toObject(Message.class);
                                List<String> deletedFor = msg.getDeletedFor();
                                if (deletedFor == null) deletedFor = new ArrayList<>();
                                if (!deletedFor.contains(currentUserId)) {
                                    deletedFor.add(currentUserId);
                                    db.collection("chats").document(chatId).collection("messages")
                                        .document(msg.getMessageId()).update("deletedFor", deletedFor);
                                }
                            }
                            Toast.makeText(this, "Chat deleted", Toast.LENGTH_SHORT).show();
                            finish();
                        });
                });
    }

    private String generateChatId(String userId1, String userId2) {
        return userId1.compareTo(userId2) < 0 
            ? userId1 + "_" + userId2 
            : userId2 + "_" + userId1;
    }

    private void sendMessage(String sender, String receiver, String message) {
        String messageId = db.collection("chats").document(chatId).collection("messages").document().getId();
        Message chatMessage = new Message(messageId, sender, receiver, message, new Date().getTime());
        
        db.collection("chats").document(chatId).collection("messages").document(messageId)
            .set(chatMessage)
            .addOnSuccessListener(aVoid -> {
                updateChatDocument(message);
                updateInbox(sender, receiver, message);
            });
    }

    private void updateChatDocument(String lastMessage) {
        Map<String, Object> chatData = new HashMap<>();
        chatData.put("participants", Arrays.asList(currentUserId, receiverId));
        chatData.put("lastMessage", lastMessage);
        chatData.put("updatedAt", new Date().getTime());
        
        db.collection("chats").document(chatId).set(chatData, SetOptions.merge());
    }

    private void updateInbox(String senderId, String receiverId, String lastMessage) {
        long timestamp = new Date().getTime();

        Conversation senderConversation = new Conversation(receiverId, receiverName, lastMessage, receiverAvatar, timestamp);
        senderConversation.setUnread(false); 
        db.collection("inbox").document(senderId).collection("conversations").document(receiverId).set(senderConversation);

        Conversation receiverConversation = new Conversation(senderId, currentUserName, lastMessage, currentUserAvatar, timestamp);
        receiverConversation.setUnread(true); 
        db.collection("inbox").document(receiverId).collection("conversations").document(senderId).set(receiverConversation);
    }

    private void readMessages(String myId, String userId) {
        messages = new ArrayList<>();
        chatAdapter = new ChatAdapter(this, messages);
        chatAdapter.setReceiverAvatar(receiverAvatar);
        recyclerView.setAdapter(chatAdapter);

        loadMessagesListener(myId, userId);
    }

    private void loadMessagesListener(String myId, String userId) {
        chatListener = db.collection("chats").document(chatId).collection("messages")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        Toast.makeText(this, "Failed to load messages", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (value == null) return;

                    for (DocumentChange dc : value.getDocumentChanges()) {
                        Message message = dc.getDocument().toObject(Message.class);
                        message.setMessageId(dc.getDocument().getId());

                        boolean isDeletedForMe = message.getDeletedFor() != null && message.getDeletedFor().contains(currentUserId);

                        if (dc.getType() == DocumentChange.Type.ADDED && !isDeletedForMe) {
                            messages.add(message);
                            
                            if (message.getReceiverId().equals(myId) && !message.isSeen()) {
                                db.collection("chats").document(chatId).collection("messages")
                                    .document(message.getMessageId()).update("seen", true);
                                db.collection("inbox").document(myId).collection("conversations")
                                    .document(userId).update("unread", false);
                            }
                        } else if (dc.getType() == DocumentChange.Type.MODIFIED) {
                            for (int i = 0; i < messages.size(); i++) {
                                if (messages.get(i).getMessageId().equals(message.getMessageId())) {
                                    if(isDeletedForMe){
                                        messages.remove(i);
                                    } else {
                                        messages.set(i, message);
                                    }
                                    break;
                                }
                            }
                        } else if (dc.getType() == DocumentChange.Type.REMOVED) {
                            for (int i = 0; i < messages.size(); i++) {
                                if (messages.get(i).getMessageId().equals(message.getMessageId())) {
                                    messages.remove(i);
                                    break;
                                }
                            }
                        }
                    }
                    chatAdapter.notifyDataSetChanged();
                    if(messages.size() > 0) {
                        recyclerView.scrollToPosition(messages.size() - 1);
                    }
                });
    }


    private void markAsRead() {
        db.collection("inbox").document(currentUserId).collection("conversations").document(receiverId).update("unread", false);
    }

    public void deleteMessageForMe(String messageId, final int position) {
        db.collection("chats").document(chatId).collection("messages").document(messageId)
            .get().addOnSuccessListener(documentSnapshot -> {
                Message message = documentSnapshot.toObject(Message.class);
                if (message != null) {
                    List<String> deletedFor = message.getDeletedFor();
                    if (deletedFor == null) deletedFor = new ArrayList<>();
                    if (!deletedFor.contains(currentUserId)) {
                        deletedFor.add(currentUserId);
                        db.collection("chats").document(chatId).collection("messages")
                            .document(messageId).update("deletedFor", deletedFor)
                            .addOnSuccessListener(aVoid -> {
                                Toast.makeText(ChatActivity.this, "Message deleted for you", Toast.LENGTH_SHORT).show();
                            });
                    }
                }
            });
    }

    public void deleteMessageForEveryone(String messageId, final int position) {
        db.collection("chats").document(chatId).collection("messages").document(messageId).delete()
            .addOnSuccessListener(aVoid -> {
                Toast.makeText(ChatActivity.this, "Message deleted for everyone", Toast.LENGTH_SHORT).show();
        });
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (blockListener1 != null) blockListener1.remove();
        if (blockListener2 != null) blockListener2.remove();
        if (chatListener != null) chatListener.remove();
    }
}
