package com.mohitt.camverz;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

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

        // Bind data
        if (!TextUtils.isEmpty(post.getUsername())) {
            holder.usernameTextView.setText(post.getUsername());
        } else {
            holder.usernameTextView.setText("Anonymous");
        }

        holder.postTextView.setText(post.getText());
        holder.timestampTextView.setText(getFormattedTimestamp(post.getTimestamp()));

        if (!TextUtils.isEmpty(post.getProfileImageUrl())) {
            Glide.with(context)
                    .load(post.getProfileImageUrl())
                    .placeholder(R.drawable.ic_user_placeholder)
                    .error(R.drawable.ic_user_placeholder)
                    .into(holder.profileImageView);
        } else {
            holder.profileImageView.setImageResource(R.drawable.ic_user_placeholder);
        }

        // --- Like Button Logic ---
        holder.likeCountTextView.setText(String.valueOf(post.getLikes().size()));

        if (currentUserId != null) {
            boolean isLiked = post.getLikes().containsKey(currentUserId);
            holder.likeButton.setImageResource(isLiked ? R.drawable.ic_like_filled : R.drawable.ic_like_outline);

            holder.likeButton.setOnClickListener(v -> {
                String postId = post.getPostId();
                if (postId == null) return;

                if (isLiked) {
                    db.collection("posts").document(postId)
                            .update("likes." + currentUserId, FieldValue.delete());
                } else {
                    db.collection("posts").document(postId)
                            .update("likes." + currentUserId, true);
                }
            });
        } else {
            holder.likeButton.setImageResource(R.drawable.ic_like_outline);
            holder.likeButton.setOnClickListener(v -> Toast.makeText(context, "You need to be logged in to like posts", Toast.LENGTH_SHORT).show());
        }

        // --- Comment Button Logic ---
        holder.commentCountTextView.setText(String.valueOf(post.getCommentCount()));
        holder.commentButton.setOnClickListener(v -> {
            Intent intent = new Intent(context, CommentActivity.class);
            intent.putExtra("postId", post.getPostId());
            context.startActivity(intent);
        });

        // --- Delete Button Visibility and Logic ---
        if (currentUserId != null && currentUserId.equals(post.getUserId())) {
            holder.deletePostButton.setVisibility(View.VISIBLE);
            holder.deletePostButton.setOnClickListener(v -> {
                new AlertDialog.Builder(context)
                        .setTitle("Delete Post")
                        .setMessage("Are you sure you want to delete this post?")
                        .setPositiveButton("Delete", (dialog, which) -> {
                            // The snapshot listener in FeedActivity will auto-update the UI on deletion.
                            db.collection("posts").document(post.getPostId()).delete()
                                    .addOnSuccessListener(aVoid -> Toast.makeText(context, "Post deleted", Toast.LENGTH_SHORT).show())
                                    .addOnFailureListener(e -> Toast.makeText(context, "Error deleting post", Toast.LENGTH_SHORT).show());
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        } else {
            holder.deletePostButton.setVisibility(View.GONE);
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
        TextView timestampTextView;
        TextView postTextView;
        ImageView deletePostButton;
        ImageView likeButton;
        TextView likeCountTextView;
        ImageView commentButton;
        TextView commentCountTextView;

        public PostViewHolder(@NonNull View itemView) {
            super(itemView);
            profileImageView = itemView.findViewById(R.id.profile_image);
            usernameTextView = itemView.findViewById(R.id.username_text_view);
            timestampTextView = itemView.findViewById(R.id.timestamp_text_view);
            postTextView = itemView.findViewById(R.id.post_text_view);
            deletePostButton = itemView.findViewById(R.id.delete_post_button);
            likeButton = itemView.findViewById(R.id.like_button);
            likeCountTextView = itemView.findViewById(R.id.like_count_text_view);
            commentButton = itemView.findViewById(R.id.comment_button);
            commentCountTextView = itemView.findViewById(R.id.comment_count_text_view);
        }
    }
}
