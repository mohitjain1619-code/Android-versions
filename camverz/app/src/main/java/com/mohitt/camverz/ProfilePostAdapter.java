package com.mohitt.camverz;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ProfilePostAdapter extends RecyclerView.Adapter<ProfilePostAdapter.ViewHolder> {

    private final Context context;
    private final List<Post> postList;
    private final FirebaseFirestore db;
    private final String currentUserId;
    private static final int DELETE_ID = 1;

    public ProfilePostAdapter(Context context, List<Post> postList) {
        this.context = context;
        this.postList = postList;
        this.db = FirebaseFirestore.getInstance();
        this.currentUserId = FirebaseAuth.getInstance().getCurrentUser() != null ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_profile_post, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Post post = postList.get(position);
        holder.postText.setText(post.getText());
        holder.timestamp.setText(getFormattedTimestamp(post.getTimestamp()));
        holder.likeCountTextView.setText(String.valueOf(post.getLikes().size()));
        holder.commentCountTextView.setText(String.valueOf(post.getCommentCount()));

        if (currentUserId != null) {
            boolean isLiked = post.getLikes().containsKey(currentUserId);
            holder.likeButton.setImageResource(isLiked ? R.drawable.ic_like_filled : R.drawable.ic_like_outline);

            holder.likeButton.setOnClickListener(v -> {
                String postId = post.getPostId();
                if (postId == null) return;

                boolean isCurrentlyLiked = post.getLikes().containsKey(currentUserId);

                // Firestore update in the background
                if (isCurrentlyLiked) {
                    db.collection("posts").document(postId)
                            .update("likes." + currentUserId, FieldValue.delete())
                            .addOnSuccessListener(aVoid -> {
                                // UI will update via Firestore snapshot listener
                            });
                } else {
                    db.collection("posts").document(postId)
                            .update("likes." + currentUserId, true)
                            .addOnSuccessListener(aVoid -> {
                                createLikeNotification(post);
                                // UI will update via Firestore snapshot listener
                            });
                }
                // Remove optimistic UI update
                // notifyItemChanged(position);
            });
        } else {
            holder.likeButton.setImageResource(R.drawable.ic_like_outline);
            holder.likeButton.setOnClickListener(v -> Toast.makeText(context, "You need to be logged in to like posts", Toast.LENGTH_SHORT).show());
        }

        holder.commentButton.setOnClickListener(v -> {
            Intent intent = new Intent(context, CommentsActivity.class);
            intent.putExtra("postId", post.getPostId());
            context.startActivity(intent);
        });

        if (currentUserId != null && currentUserId.equals(post.getUserId())) {
            holder.postMenuButton.setVisibility(View.VISIBLE);
            holder.postMenuButton.setOnClickListener(v -> showPopupMenu(holder.postMenuButton, post, position));
        } else {
            holder.postMenuButton.setVisibility(View.GONE);
        }
    }

    private void showPopupMenu(View view, Post post, int position) {
        PopupMenu popup = new PopupMenu(context, view);
        popup.getMenu().add(0, DELETE_ID, 0, "Delete"); // Add menu item programmatically
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == DELETE_ID) {
                new AlertDialog.Builder(context)
                        .setTitle("Delete Post")
                        .setMessage("Are you sure you want to delete this post?")
                        .setPositiveButton("Delete", (dialog, which) -> deletePost(post, position))
                        .setNegativeButton("Cancel", null)
                        .show();
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void deletePost(Post post, int position) {
        // Try deleting associated storage (image or voice) if present
        try {
            String url = post.getImageUrl() != null ? post.getImageUrl() : post.getVoiceUrl();
            if (url != null && !url.isEmpty()) {
                FirebaseStorage.getInstance().getReferenceFromUrl(url).delete();
            }
        } catch (Exception ignored) {}

        db.collection("posts").document(post.getPostId()).delete()
                .addOnSuccessListener(aVoid -> {
                    postList.remove(position);
                    notifyItemRemoved(position);
                    notifyItemRangeChanged(position, postList.size());
                    Toast.makeText(context, "Post deleted", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> Toast.makeText(context, "Error deleting post", Toast.LENGTH_SHORT).show());
    }

    private void createLikeNotification(Post post) {
        if (currentUserId.equals(post.getUserId())) return;

        db.collection("users").document(currentUserId).get().addOnSuccessListener(documentSnapshot -> {
            if (documentSnapshot.exists()) {
                User currentUser = documentSnapshot.toObject(User.class);
                if (currentUser == null) return;

                String notificationId = db.collection("notifications").document().getId();
                Notification notification = new Notification();
                notification.setNotificationId(notificationId);
                notification.setTriggeringUserId(currentUserId);
                notification.setTriggeringUserName(currentUser.getName());
                notification.setTriggeringUserAvatar(currentUser.getAvatar());
                notification.setTargetUserId(post.getUserId());
                notification.setType("like");
                notification.setPostId(post.getPostId());
                notification.setPostText(post.getText());
                notification.setTimestamp(new Date().getTime());
                notification.setRead(false);

                db.collection("notifications").document(notificationId).set(notification);
            }
        });
    }

    @Override
    public int getItemCount() {
        return postList.size();
    }

    private String getFormattedTimestamp(long timestamp) {
        SimpleDateFormat sdf = new SimpleDateFormat("hh:mm a", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView postText;
        TextView timestamp;
        ImageView postMenuButton;
        ImageView likeButton;
        TextView likeCountTextView;
        ImageView commentButton;
        TextView commentCountTextView;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            postText = itemView.findViewById(R.id.post_text);
            timestamp = itemView.findViewById(R.id.timestamp);
            postMenuButton = itemView.findViewById(R.id.post_menu_button);
            likeButton = itemView.findViewById(R.id.like_button);
            likeCountTextView = itemView.findViewById(R.id.like_count_text_view);
            commentButton = itemView.findViewById(R.id.comment_button);
            commentCountTextView = itemView.findViewById(R.id.comment_count_text_view);
        }
    }
}
