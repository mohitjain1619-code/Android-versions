package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

public class CommentActivity extends AppCompatActivity implements CommentAdapter.OnCommentInteractionListener {

    private RecyclerView commentsRecyclerView;
    private CommentAdapter commentAdapter;
    private List<Comment> commentList;
    private EditText commentEditText;
    private Button postCommentButton;
    private String postId;
    private FirebaseFirestore db;
    private String replyingToCommentId; // To keep track of which comment is being replied to

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_comment);

        postId = getIntent().getStringExtra("postId");
        db = FirebaseFirestore.getInstance();

        commentsRecyclerView = findViewById(R.id.comments_recycler_view);
        commentEditText = findViewById(R.id.comment_edit_text);
        postCommentButton = findViewById(R.id.post_comment_button);

        commentsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        commentList = new ArrayList<>();
        commentAdapter = new CommentAdapter(this, commentList, this);
        commentsRecyclerView.setAdapter(commentAdapter);

        loadComments();

        postCommentButton.setOnClickListener(v -> postComment());
    }

    private void loadComments() {
        db.collection("posts").document(postId).collection("comments")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener((snapshots, e) -> {
                    if (e != null) {
                        // Handle error
                        return;
                    }

                    for (DocumentChange dc : snapshots.getDocumentChanges()) {
                        Comment comment = dc.getDocument().toObject(Comment.class);
                        switch (dc.getType()) {
                            case ADDED:
                                if (comment.getParentId() == null) {
                                    commentList.add(comment);
                                } else {
                                    // Find parent and add as a reply
                                    for (int i = 0; i < commentList.size(); i++) {
                                        if (commentList.get(i).getCommentId().equals(comment.getParentId())) {
                                            commentList.add(i + 1, comment);
                                            break;
                                        }
                                    }
                                }
                                break;
                            case MODIFIED:
                                for (int i = 0; i < commentList.size(); i++) {
                                    if (commentList.get(i).getCommentId().equals(comment.getCommentId())) {
                                        commentList.set(i, comment);
                                        break;
                                    }
                                }
                                break;
                            case REMOVED:
                                commentList.removeIf(c -> c.getCommentId().equals(comment.getCommentId()));
                                break;
                        }
                    }
                    commentAdapter.notifyDataSetChanged();
                });
    }

    private void postComment() {
        String commentText = commentEditText.getText().toString().trim();
        if (commentText.isEmpty()) {
            return;
        }

        String commentId = UUID.randomUUID().toString();
        String currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();

        Comment comment = new Comment();
        comment.setCommentId(commentId);
        comment.setText(commentText);
        comment.setUserId(currentUserId);
        comment.setTimestamp(new Date().getTime());
        if (replyingToCommentId != null) {
            comment.setParentId(replyingToCommentId);
        }


        db.collection("posts").document(postId).collection("comments").document(commentId).set(comment)
                .addOnSuccessListener(aVoid -> {
                    db.collection("posts").document(postId).update("commentCount", FieldValue.increment(1));
                    commentEditText.setText("");
                    replyingToCommentId = null; // Reset reply state
                    Toast.makeText(this, "Comment posted", Toast.LENGTH_SHORT).show();

                     db.collection("users").document(currentUserId).get().addOnSuccessListener(userDocument -> {
                        if (userDocument.exists()) {
                            User currentUser = userDocument.toObject(User.class);
                            if (currentUser == null) return;

                            db.collection("posts").document(postId).get().addOnSuccessListener(postDocument -> {
                                if (postDocument.exists()) {
                                    Post post = postDocument.toObject(Post.class);
                                    if (post == null) return;

                                    createCommentNotification(commentText, currentUser, post);
                                }
                            });
                        }
                    });
                });
    }

    private void createCommentNotification(String commentText, User currentUser, Post post) {
        if (currentUser.getUid().equals(post.getUserId())) return;

        String notificationId = db.collection("notifications").document().getId();
        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setTriggeringUserId(currentUser.getUid());
        notification.setTriggeringUserName(currentUser.getName());
        notification.setTriggeringUserAvatar(currentUser.getAvatar());
        notification.setTargetUserId(post.getUserId());
        notification.setType("comment");
        notification.setPostId(postId);
        notification.setPostText(post.getText());
        notification.setTimestamp(new Date().getTime());
        notification.setRead(false);

        db.collection("notifications").document(notificationId).set(notification);
    }

    @Override
    public void onLikeClicked(String commentId) {
        String userId = FirebaseAuth.getInstance().getUid();
        db.collection("posts").document(postId).collection("comments").document(commentId)
                .get().addOnSuccessListener(documentSnapshot -> {
            List<String> likes = (List<String>) documentSnapshot.get("likes");
            if (likes != null && likes.contains(userId)) {
                db.collection("posts").document(postId).collection("comments").document(commentId)
                        .update("likes", FieldValue.arrayRemove(userId));
            } else {
                db.collection("posts").document(postId).collection("comments").document(commentId)
                        .update("likes", FieldValue.arrayUnion(userId));
            }
        });
    }

    @Override
    public void onReplyClicked(String commentId) {
        replyingToCommentId = commentId;
        commentEditText.setHint("Replying to a comment...");
        commentEditText.requestFocus();
    }

    @Override
    public void onDeleteClicked(String commentId) {
        db.collection("posts").document(postId).collection("comments").document(commentId)
                .delete();
    }

    @Override
    public void onUserClicked(String userId) {
        Intent intent = new Intent(this, ProfileActivity.class);
        intent.putExtra("userId", userId);
        startActivity(intent);
    }
}
