package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class FeedActivity extends AppCompatActivity {

    private static final String TAG = "FeedActivity";
    private RecyclerView postsRecyclerView;
    private FloatingActionButton fabCreatePost;
    private TextView filterAll, filterGay, filterLesbian, filterStraight;
    private SwipeRefreshLayout swipeRefreshLayout;

    private FirebaseFirestore db;
    private PostAdapter adapter;
    private List<Post> postList;
    private String currentCategory = "all";
    private ListenerRegistration postsListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_feed);

        db = FirebaseFirestore.getInstance();

        postsRecyclerView = findViewById(R.id.posts_recycler_view);
        fabCreatePost = findViewById(R.id.fab_create_post);
        filterAll = findViewById(R.id.filter_all);
        filterGay = findViewById(R.id.filter_gay);
        filterLesbian = findViewById(R.id.filter_lesbian);
        filterStraight = findViewById(R.id.filter_straight);
        swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);

        postsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        postList = new ArrayList<>();
        adapter = new PostAdapter(this, postList);
        postsRecyclerView.setAdapter(adapter);

        fabCreatePost.setOnClickListener(v -> startActivity(new Intent(this, CreatePostActivity.class)));

        filterAll.setOnClickListener(v -> setCategory("all"));
        filterGay.setOnClickListener(v -> setCategory("gay"));
        filterLesbian.setOnClickListener(v -> setCategory("lesbian"));
        filterStraight.setOnClickListener(v -> setCategory("straight"));

        swipeRefreshLayout.setOnRefreshListener(this::listenForPosts);

        setCategory(currentCategory);
    }

    private void setCategory(String category) {
        currentCategory = category;
        // Update UI to show selected category
        listenForPosts();
    }

    private void listenForPosts() {
        swipeRefreshLayout.setRefreshing(true);

        if (postsListener != null) {
            postsListener.remove();
        }

        long now = new Date().getTime();

        Query query;
        if (currentCategory.equals("all")) {
            query = db.collection("posts")
                    .whereGreaterThan("expiryTimestamp", now)
                    .orderBy("expiryTimestamp", Query.Direction.DESCENDING);
        } else {
            query = db.collection("posts")
                    .whereEqualTo("category", currentCategory)
                    .whereGreaterThan("expiryTimestamp", now)
                    .orderBy("expiryTimestamp", Query.Direction.DESCENDING);
        }

        postsListener = query.addSnapshotListener((snapshots, e) -> {
            swipeRefreshLayout.setRefreshing(false);
            if (e != null) {
                Log.w(TAG, "Listen failed.", e);
                return;
            }

            for (DocumentChange dc : snapshots.getDocumentChanges()) {
                QueryDocumentSnapshot doc = dc.getDocument();
                Post post = doc.toObject(Post.class);
                post.setPostId(doc.getId());

                int index = findPostIndexById(post.getPostId());

                switch (dc.getType()) {
                    case ADDED:
                        if (index == -1) {
                            postList.add(0, post);
                            adapter.notifyItemInserted(0);
                        }
                        break;
                    case MODIFIED:
                        if (index != -1) {
                            postList.set(index, post);
                            adapter.notifyItemChanged(index);
                        }
                        break;
                    case REMOVED:
                        if (index != -1) {
                            postList.remove(index);
                            adapter.notifyItemRemoved(index);
                        }
                        break;
                }
            }
        });
    }

    private int findPostIndexById(String postId) {
        for (int i = 0; i < postList.size(); i++) {
            if (postList.get(i).getPostId().equals(postId)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (postsListener != null) {
            postsListener.remove();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        listenForPosts();
    }
}
