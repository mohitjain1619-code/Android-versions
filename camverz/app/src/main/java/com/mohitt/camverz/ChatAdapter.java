package com.mohitt.camverz;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import de.hdodenhof.circleimageview.CircleImageView;

public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.ViewHolder> {

    private static final int MSG_TYPE_LEFT = 0;
    private static final int MSG_TYPE_RIGHT = 1;

    private final Context context;
    private final List<Message> messages;
    private String receiverAvatar;

    public ChatAdapter(Context context, List<Message> messages) {
        this.context = context;
        this.messages = messages;
        this.receiverAvatar = "";
    }
    
    public void setReceiverAvatar(String avatar) {
        this.receiverAvatar = avatar;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layoutRes = (viewType == MSG_TYPE_RIGHT) ? R.layout.item_message_sent : R.layout.item_message_received;
        View view = LayoutInflater.from(context).inflate(layoutRes, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Message message = messages.get(position);
        holder.messageText.setText(message.getMessage());

        if (message.getTimestamp() > 0) {
            SimpleDateFormat sdf = new SimpleDateFormat("hh:mm a", Locale.getDefault());
            String formattedTime = sdf.format(new Date(message.getTimestamp()));
            holder.timestamp.setText(formattedTime);
        }

        if (getItemViewType(position) == MSG_TYPE_RIGHT) {
            if (message.isSeen()) {
                holder.seenStatus.setVisibility(View.VISIBLE);
                holder.seenStatus.setText("Seen");
            } else {
                holder.seenStatus.setVisibility(View.GONE);
            }
        } else {
            // For received messages, show avatar
            if (holder.profileImage != null) {
                // If receiverAvatar is passed, use it, otherwise fetch
                if (receiverAvatar != null && !receiverAvatar.isEmpty()) {
                     int avatarResId = context.getResources().getIdentifier(receiverAvatar, "drawable", context.getPackageName());
                    if (avatarResId != 0) {
                        Glide.with(context).load(avatarResId).placeholder(R.drawable.av1).into(holder.profileImage);
                    } else {
                        Glide.with(context).load(R.drawable.av1).into(holder.profileImage);
                    }
                } else {
                    // Fetch user info if not available (less efficient for list)
                    FirebaseFirestore.getInstance().collection("users").document(message.getSenderId()).get()
                    .addOnSuccessListener(documentSnapshot -> {
                        User user = documentSnapshot.toObject(User.class);
                        if (user != null && user.getAvatar() != null) {
                             int avatarResId = context.getResources().getIdentifier(user.getAvatar(), "drawable", context.getPackageName());
                            if (avatarResId != 0) {
                                Glide.with(context).load(avatarResId).placeholder(R.drawable.av1).into(holder.profileImage);
                            } else {
                                Glide.with(context).load(R.drawable.av1).into(holder.profileImage);
                            }
                        } else {
                             Glide.with(context).load(R.drawable.av1).into(holder.profileImage);
                        }
                    });
                }
                
                holder.profileImage.setOnClickListener(v -> {
                    Intent intent = new Intent(context, ProfileActivity.class);
                    intent.putExtra("userId", message.getSenderId());
                    context.startActivity(intent);
                });
            }
        }

        holder.itemView.setOnLongClickListener(v -> {
            showDeleteDialog(message, position);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        public TextView messageText;
        public TextView timestamp;
        public TextView seenStatus;
        public CircleImageView profileImage;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            messageText = itemView.findViewById(R.id.text_message_body);
            timestamp = itemView.findViewById(R.id.text_message_time);
            seenStatus = itemView.findViewById(R.id.text_message_seen);
            profileImage = itemView.findViewById(R.id.image_message_profile);
        }
    }

    @Override
    public int getItemViewType(int position) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser != null && messages.get(position).getSenderId().equals(currentUser.getUid())) {
            return MSG_TYPE_RIGHT;
        } else {
            return MSG_TYPE_LEFT;
        }
    }

    private void showDeleteDialog(final Message message, final int position) {
        final CharSequence[] options;
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser != null && message.getSenderId().equals(currentUser.getUid())) {
            options = new CharSequence[]{"Delete for Me", "Delete for Everyone", "Cancel"};
        } else {
            options = new CharSequence[]{"Delete for Me", "Cancel"};
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Delete Message");
        builder.setItems(options, (dialog, item) -> {
            if (options[item].equals("Delete for Me")) {
                ((ChatActivity) context).deleteMessageForMe(message.getMessageId(), position);
            } else if (options[item].equals("Delete for Everyone")) {
                ((ChatActivity) context).deleteMessageForEveryone(message.getMessageId(), position);
            } else if (options[item].equals("Cancel")) {
                dialog.dismiss();
            }
        });
        builder.show();
    }
}
