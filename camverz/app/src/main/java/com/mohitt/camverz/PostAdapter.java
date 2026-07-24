package com.mohitt.camverz;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;

import java.util.Date;
import java.util.List;

public class PostAdapter extends RecyclerView.Adapter<PostAdapter.PostViewHolder> {

    private static final String TAG = "PostAdapter";
    private Context context;
    private List<Post> postList;
    private FirebaseFirestore db;
    private String currentUserId;

    public PostAdapter(Context context, List<Post> postList) {
        this.context = context;
        this.postList = postList;
        this.db = FirebaseFirestore.getInstance();
        if (FirebaseAuth.getInstance().getCurrentUser() != null) {
            this.currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        }
    }

    @NonNull
    @Override
    public PostViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_post, parent, false);
        return new PostViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PostViewHolder holder, int position) {
        Post post = postList.get(position);
        if (post == null) {
            Log.e(TAG, "Post object is null at position: " + position);
            return;
        }

        // Set user info
        db.collection("users").document(post.getUserId()).get().addOnSuccessListener(documentSnapshot -> {
            if (documentSnapshot.exists()) {
                User user = documentSnapshot.toObject(User.class);
                if (user != null) {
                    holder.usernameTextView.setText(user.getName());
                    
                    // ✅ Show verification badge if user is verified
                    if (user.isVerified()) {
                        holder.verificationBadge.setVisibility(View.VISIBLE);
                    } else {
                        holder.verificationBadge.setVisibility(View.GONE);
                    }
                    
                    if (user.getAvatar() != null && !user.getAvatar().isEmpty()) {
                        int avatarResId = context.getResources().getIdentifier(user.getAvatar(), "drawable", context.getPackageName());
                        if (avatarResId != 0) {
                            Glide.with(context).load(avatarResId).placeholder(R.drawable.ic_user_placeholder).into(holder.profileImageView);
                        } else {
                            Glide.with(context).load(R.drawable.ic_user_placeholder).into(holder.profileImageView);
                        }
                    } else {
                        holder.profileImageView.setImageResource(R.drawable.ic_user_placeholder);
                    }
                }
            }
        });

        holder.postTextView.setText(post.getText());
        holder.timestampTextView.setText(getFormattedTimestamp(post.getTimestamp()));

        // --- Like Button Logic ---
        holder.likeCountTextView.setText(String.valueOf(post.getLikes().size()));

        if (currentUserId != null) {
            boolean isLiked = post.getLikes().containsKey(currentUserId);
            holder.likeButton.setImageResource(isLiked ? R.drawable.ic_like_filled : R.drawable.ic_like_outline);

            holder.likeButton.setOnClickListener(v -> {
                String postId = post.getPostId();
                if (postId == null) return;

                boolean isCurrentlyLiked = post.getLikes().containsKey(currentUserId);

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
            });
        } else {
            holder.likeButton.setImageResource(R.drawable.ic_like_outline);
            holder.likeButton.setOnClickListener(v -> Toast.makeText(context, "You need to be logged in to like posts", Toast.LENGTH_SHORT).show());
        }

        // --- Comment Button Logic ---
        holder.commentCountTextView.setText(String.valueOf(post.getCommentCount()));
        holder.commentButton.setOnClickListener(v -> {
            Intent intent = new Intent(context, CommentsActivity.class);
            intent.putExtra("postId", post.getPostId());
            context.startActivity(intent);
        });

        // --- Post Menu Logic ---
        if (currentUserId != null && currentUserId.equals(post.getUserId())) {
            holder.postMenuButton.setVisibility(View.VISIBLE);
            holder.postMenuButton.setOnClickListener(v -> {
                PopupMenu popup = new PopupMenu(context, holder.postMenuButton);
                popup.getMenuInflater().inflate(R.menu.post_menu, popup.getMenu());
                popup.setOnMenuItemClickListener(item -> {
                    if (item.getItemId() == R.id.action_delete_post) {
                        new AlertDialog.Builder(context)
                                .setTitle("Delete Post")
                                .setMessage("Are you sure you want to delete this post?")
                                .setPositiveButton("Delete", (dialog, which) -> {
                                    // Try deleting associated storage (image or voice) if present
                                    try {
                                        String url = post.getImageUrl() != null ? post.getImageUrl() : post.getVoiceUrl();
                                        if (url != null && !url.isEmpty()) {
                                            FirebaseStorage.getInstance().getReferenceFromUrl(url).delete();
                                        }
                                    } catch (Exception ignored) {}

                                    db.collection("posts").document(post.getPostId()).delete()
                                            .addOnSuccessListener(aVoid -> Toast.makeText(context, "Post deleted", Toast.LENGTH_SHORT).show())
                                            .addOnFailureListener(e -> Toast.makeText(context, "Error deleting post", Toast.LENGTH_SHORT).show());
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                        return true;
                    }
                    return false;
                });
                popup.show();
            });
        } else {
            holder.postMenuButton.setVisibility(View.GONE);
        }

        // --- Profile Click Logic ---
        View.OnClickListener profileClickListener = v -> {
            Intent intent = new Intent(context, ProfileActivity.class);
            intent.putExtra("userId", post.getUserId());
            context.startActivity(intent);
        };

        holder.profileImageView.setOnClickListener(profileClickListener);
        holder.usernameTextView.setOnClickListener(profileClickListener);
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

    private String getFormattedTimestamp(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;
        long seconds = diff / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;

        if (days > 0) {
            return days + "d ago";
        } else if (hours > 0) {
            return hours + "h ago";
        } else if (minutes > 0) {
            return minutes + "m ago";
        } else {
            return "just now";
        }
    }

    @Override
    public int getItemCount() {
        return postList.size();
    }

    public static class PostViewHolder extends RecyclerView.ViewHolder {
        ImageView profileImageView;
        TextView usernameTextView;
        ImageView verificationBadge;
        TextView timestampTextView;
        TextView postTextView;
        ImageView postMenuButton;
        ImageView likeButton;
        TextView likeCountTextView;
        ImageView commentButton;
        TextView commentCountTextView;

        public PostViewHolder(@NonNull View itemView) {
            super(itemView);
            profileImageView = itemView.findViewById(R.id.profile_image);
            usernameTextView = itemView.findViewById(R.id.username_text_view);
            verificationBadge = itemView.findViewById(R.id.post_verification_badge);
            timestampTextView = itemView.findViewById(R.id.timestamp_text_view);
            postTextView = itemView.findViewById(R.id.post_text_view);
            postMenuButton = itemView.findViewById(R.id.post_menu_button);
            likeButton = itemView.findViewById(R.id.like_button);
            likeCountTextView = itemView.findViewById(R.id.like_count_text_view);
            commentButton = itemView.findViewById(R.id.comment_button);
            commentCountTextView = itemView.findViewById(R.id.comment_count_text_view);
        }
    }
}
