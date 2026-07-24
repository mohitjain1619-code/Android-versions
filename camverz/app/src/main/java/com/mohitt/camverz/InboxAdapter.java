package com.mohitt.camverz;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import de.hdodenhof.circleimageview.CircleImageView;

public class InboxAdapter extends RecyclerView.Adapter<InboxAdapter.InboxViewHolder> {

    private Context context;
    private List<Conversation> conversationList;
    private FirebaseFirestore db;
    private String currentUserId;


    public InboxAdapter(Context context, List<Conversation> conversationList) {
        this.context = context;
        this.conversationList = conversationList;
        this.db = FirebaseFirestore.getInstance();
        this.currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
    }

    @NonNull
    @Override
    public InboxViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_inbox, parent, false);
        return new InboxViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull InboxViewHolder holder, int position) {
        Conversation conversation = conversationList.get(position);
        holder.nameTextView.setText(conversation.getName());
        holder.lastMessageTextView.setText(conversation.getLastMessage());
        holder.timestampTextView.setText(getFormattedTimestamp(conversation.getLastActivity()));

        String avatarName = conversation.getProfileImageUrl();
        if (avatarName != null && !avatarName.isEmpty()) {
            int avatarResId = context.getResources().getIdentifier(avatarName, "drawable", context.getPackageName());
            if (avatarResId != 0) {
                Glide.with(context).load(avatarResId).placeholder(R.drawable.av1).into(holder.profileImageView);
            } else {
                Glide.with(context).load(R.drawable.av1).into(holder.profileImageView);
            }
        } else {
            Glide.with(context).load(R.drawable.av1).into(holder.profileImageView);
        }

        if (conversation.isUnread()) {
            holder.lastMessageTextView.setTypeface(null, Typeface.BOLD);
            holder.lastMessageTextView.setTextColor(ContextCompat.getColor(context, R.color.white));
            holder.unreadIndicator.setVisibility(View.VISIBLE);
        } else {
            holder.lastMessageTextView.setTypeface(null, Typeface.NORMAL);
            holder.lastMessageTextView.setTextColor(ContextCompat.getColor(context, R.color.light_gray));
            holder.unreadIndicator.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            Intent intent = new Intent(context, ChatActivity.class);
            intent.putExtra("userId", conversation.getUserId());
            intent.putExtra("userName", conversation.getName());
            intent.putExtra("userAvatar", conversation.getProfileImageUrl());
            context.startActivity(intent);
        });

        // Open profile on avatar click
        holder.profileImageView.setOnClickListener(v -> {
            Intent intent = new Intent(context, ProfileActivity.class);
            intent.putExtra("userId", conversation.getUserId());
            context.startActivity(intent);
        });

        holder.itemView.setOnLongClickListener(v -> {
            new AlertDialog.Builder(context)
                    .setTitle("Delete Chat")
                    .setMessage("Are you sure you want to delete this chat?")
                    .setPositiveButton("Delete", (dialog, which) -> {
                        deleteConversation(conversation.getUserId(), holder.getAdapterPosition());
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return conversationList.size();
    }

    private String getFormattedTimestamp(long timestamp) {
        SimpleDateFormat sdf = new SimpleDateFormat("hh:mm a", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    private void deleteConversation(String userId, int position) {
        // Generate chatId
        String chatId = generateChatId(currentUserId, userId);
        
        // 1. Delete conversation from inbox
        db.collection("inbox").document(currentUserId).collection("conversations").document(userId)
                .delete()
                .addOnSuccessListener(aVoid -> {
                    // 2. Mark all messages in this chat as deleted for current user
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
                            
                            // Remove from UI
                            if (position >= 0 && position < conversationList.size()) {
                                conversationList.remove(position);
                                notifyItemRemoved(position);
                            }
                            Toast.makeText(context, "Chat deleted", Toast.LENGTH_SHORT).show();
                        });
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(context, "Failed to delete chat", Toast.LENGTH_SHORT).show();
                });
    }

    private String generateChatId(String userId1, String userId2) {
        return userId1.compareTo(userId2) < 0 
            ? userId1 + "_" + userId2 
            : userId2 + "_" + userId1;
    }

    public static class InboxViewHolder extends RecyclerView.ViewHolder {
        CircleImageView profileImageView;
        TextView nameTextView;
        TextView lastMessageTextView;
        TextView timestampTextView;
        View unreadIndicator;

        public InboxViewHolder(@NonNull View itemView) {
            super(itemView);
            profileImageView = itemView.findViewById(R.id.profileImageView);
            nameTextView = itemView.findViewById(R.id.nameTextView);
            lastMessageTextView = itemView.findViewById(R.id.lastMessageTextView);
            timestampTextView = itemView.findViewById(R.id.timestampTextView);
            unreadIndicator = itemView.findViewById(R.id.unread_indicator);
        }
    }
}
