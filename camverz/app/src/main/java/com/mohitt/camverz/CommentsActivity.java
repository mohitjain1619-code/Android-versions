package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.Nullable;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CommentsActivity extends AppCompatActivity implements CommentAdapter.OnCommentInteractionListener {

    private RecyclerView recyclerView;
    private CommentAdapter adapter;
    private List<Comment> commentList;
    private EditText commentEditText;
    private ImageView sendButton;

    private FirebaseFirestore firestore;
    private String postId;
    private String replyingToCommentId; // To keep track of which comment is being replied to

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_comments);

        firestore = FirebaseFirestore.getInstance();
        postId = getIntent().getStringExtra("postId");

        recyclerView = findViewById(R.id.comments_recycler_view);
        commentEditText = findViewById(R.id.comment_edit_text);
        sendButton = findViewById(R.id.send_comment_button);

        commentList = new ArrayList<>();
        adapter = new CommentAdapter(this, commentList, this);

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        sendButton.setOnClickListener(v -> postComment());

        loadComments();
    }

    private void loadComments() {
        firestore.collection("posts").document(postId).collection("comments")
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
                    adapter.notifyDataSetChanged();
                });
    }

    private void postComment() {
        String commentText = commentEditText.getText().toString().trim();
        if (commentText.isEmpty()) {
            return;
        }

        String commentId = UUID.randomUUID().toString();
        String userId = FirebaseAuth.getInstance().getUid();

        Comment comment = new Comment();
        comment.setCommentId(commentId);
        comment.setText(commentText);
        comment.setUserId(userId);
        comment.setTimestamp(System.currentTimeMillis());
        if (replyingToCommentId != null) {
            comment.setParentId(replyingToCommentId);
        }

        firestore.collection("posts").document(postId).collection("comments").document(commentId)
                .set(comment)
                .addOnSuccessListener(aVoid -> {
                    firestore.collection("posts").document(postId).update("commentCount", FieldValue.increment(1));
                    commentEditText.setText("");

                    firestore.collection("users").document(userId).get().addOnSuccessListener(userDocument -> {
                        if (userDocument.exists()) {
                            User currentUser = userDocument.toObject(User.class);
                            if (currentUser == null) return;

                            if (replyingToCommentId != null) {
                                firestore.collection("posts").document(postId).collection("comments").document(replyingToCommentId).get()
                                        .addOnSuccessListener(documentSnapshot -> {
                                            Comment originalComment = documentSnapshot.toObject(Comment.class);
                                            if (originalComment != null) {
                                                createReplyNotification(commentText, currentUser, originalComment.getUserId());
                                            }
                                        });
                                replyingToCommentId = null; // Reset reply state
                            } else {
                                firestore.collection("posts").document(postId).get().addOnSuccessListener(postDocument -> {
                                    if (postDocument.exists()) {
                                        Post post = postDocument.toObject(Post.class);
                                        if (post == null) return;

                                        createCommentNotification(commentText, currentUser, post);
                                    }
                                });
                            }
                        }
                    });
                    Toast.makeText(this, "Comment posted", Toast.LENGTH_SHORT).show();
                });
    }

    private void createCommentNotification(String commentText, User currentUser, Post post) {
        if (currentUser.getUid().equals(post.getUserId())) return;

        String notificationId = firestore.collection("notifications").document().getId();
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

        firestore.collection("notifications").document(notificationId).set(notification);
    }

    private void createReplyNotification(String commentText, User currentUser, String targetUserId) {
        if (currentUser.getUid().equals(targetUserId)) return;

        String notificationId = firestore.collection("notifications").document().getId();
        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setTriggeringUserId(currentUser.getUid());
        notification.setTriggeringUserName(currentUser.getName());
        notification.setTriggeringUserAvatar(currentUser.getAvatar());
        notification.setTargetUserId(targetUserId);
        notification.setType("reply");
        notification.setPostId(postId);
        notification.setPostText(commentText); // The reply text
        notification.setTimestamp(new Date().getTime());
        notification.setRead(false);

        firestore.collection("notifications").document(notificationId).set(notification);
    }


    @Override
    public void onLikeClicked(String commentId) {
        String userId = FirebaseAuth.getInstance().getUid();
        firestore.collection("posts").document(postId).collection("comments").document(commentId)
                .get().addOnSuccessListener(documentSnapshot -> {
            List<String> likes = (List<String>) documentSnapshot.get("likes");
            if (likes != null && likes.contains(userId)) {
                firestore.collection("posts").document(postId).collection("comments").document(commentId)
                        .update("likes", FieldValue.arrayRemove(userId));
            } else {
                firestore.collection("posts").document(postId).collection("comments").document(commentId)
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
        firestore.collection("posts").document(postId).collection("comments").document(commentId)
                .delete();
    }

    @Override
    public void onUserClicked(String userId) {
        Intent intent = new Intent(this, ProfileActivity.class);
        intent.putExtra("userId", userId);
        startActivity(intent);
    }
}
