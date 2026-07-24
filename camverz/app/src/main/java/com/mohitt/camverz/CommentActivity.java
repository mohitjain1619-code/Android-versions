package com.mohitt.camverz;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class CommentActivity extends AppCompatActivity {

    private RecyclerView commentsRecyclerView;
    private CommentAdapter commentAdapter;
    private List<Comment> commentList;
    private EditText commentEditText;
    private Button postCommentButton;
    private String postId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_comment);

        postId = getIntent().getStringExtra("postId");

        commentsRecyclerView = findViewById(R.id.comments_recycler_view);
        commentEditText = findViewById(R.id.comment_edit_text);
        postCommentButton = findViewById(R.id.post_comment_button);

        commentsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        commentList = new ArrayList<>();
        commentAdapter = new CommentAdapter(this, commentList);
        commentsRecyclerView.setAdapter(commentAdapter);

        loadComments();

        postCommentButton.setOnClickListener(v -> postComment());
    }

    private void loadComments() {
        FirebaseFirestore.getInstance().collection("posts").document(postId).collection("comments")
                .orderBy("timestamp")
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        return;
                    }
                    commentList.clear();
                    commentList.addAll(value.toObjects(Comment.class));
                    commentAdapter.notifyDataSetChanged();
                });
    }

    private void postComment() {
        String commentText = commentEditText.getText().toString().trim();
        if (commentText.isEmpty()) {
            return;
        }

        String userId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        String userName = FirebaseAuth.getInstance().getCurrentUser().getDisplayName();
        String userAvatar = ""; // You need to get the user's avatar URL

        Comment comment = new Comment(userId, userName, userAvatar, commentText, new Date().getTime());

        FirebaseFirestore.getInstance().collection("posts").document(postId).collection("comments").add(comment);
        FirebaseFirestore.getInstance().collection("posts").document(postId).update("commentCount", FieldValue.increment(1));

        commentEditText.setText("");
        Toast.makeText(this, "Comment posted", Toast.LENGTH_SHORT).show();
    }
}
