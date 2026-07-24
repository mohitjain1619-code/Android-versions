package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class FeedActivity extends BaseActivity {

    private static final String TAG = "FeedActivity";
    private RecyclerView postsRecyclerView;
    private FloatingActionButton fabCreatePost;
    private TextView filterAll, filterMale, filterFemale;
    private SwipeRefreshLayout swipeRefreshLayout;

    private FirebaseFirestore db;
    private PostAdapter adapter;
    private List<Post> postList;
    private String currentCategory = "all";
    private ListenerRegistration postsListener;
    private List<String> blockedUserIds = new ArrayList<>();
    private String currentUserGender = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_feed);

        // Back button
        findViewById(R.id.back_button_container).setOnClickListener(v -> {
            Log.d(TAG, "Back button clicked");
            finish();
        });

        // Create Post Button
        findViewById(R.id.fab_create_post).setOnClickListener(v -> {
            Log.d(TAG, "Create post clicked");
            startActivity(new Intent(this, CreatePostActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        // Floating Menu Buttons
        findViewById(R.id.menu_home_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_explore_btn).setOnClickListener(v -> {
            // Already on Explore
        });
        findViewById(R.id.menu_messages_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, InboxActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_profile_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, ProfileActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });

        db = FirebaseFirestore.getInstance();

        postsRecyclerView = findViewById(R.id.posts_recycler_view);
        filterAll = findViewById(R.id.filter_all);
        filterMale = findViewById(R.id.filter_male);
        filterFemale = findViewById(R.id.filter_female);
        swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);

        postsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        postList = new ArrayList<>();
        adapter = new PostAdapter(this, postList);
        postsRecyclerView.setAdapter(adapter);

        filterAll.setOnClickListener(v -> {
            Log.d(TAG, "Filter ALL clicked");
            setCategory("all");
        });
        filterMale.setOnClickListener(v -> {
            Log.d(TAG, "Filter MALE clicked");
            setCategory("male");
        });
        filterFemale.setOnClickListener(v -> {
            Log.d(TAG, "Filter FEMALE clicked");
            setCategory("female");
        });

        swipeRefreshLayout.setOnRefreshListener(this::refreshData);

        updateFilterButtons();
        fetchCurrentUserGender();
    }

    private void fetchCurrentUserGender() {
        String currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        db.collection("users").document(currentUserId).get().addOnSuccessListener(documentSnapshot -> {
            if (documentSnapshot.exists()) {
                currentUserGender = documentSnapshot.getString("gender");
            }
            refreshData(); // Initial load after getting gender
        }).addOnFailureListener(e -> {
            Log.e(TAG, "Failed to get user gender", e);
            refreshData();
        });
    }

    private void refreshData() {
        loadBlockedUsers();
    }

    private void loadBlockedUsers() {
        String currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        if (currentUserId != null) {
            db.collection("users").document(currentUserId).collection("blocked_users")
                    .get()
                    .addOnSuccessListener(snapshots -> {
                        blockedUserIds.clear();
                        for (QueryDocumentSnapshot doc : snapshots) {
                            blockedUserIds.add(doc.getId());
                        }
                        listenForPosts();
                    })
                    .addOnFailureListener(e -> {
                        Log.e(TAG, "Error loading blocked users", e);
                        listenForPosts(); // Proceed even if blocked list fails
                    });
        } else {
            listenForPosts();
        }
    }

    private void setCategory(String category) {
        currentCategory = category;
        updateFilterButtons();
        loadBlockedUsers(); // Load blocked users before listening
    }

    private void updateFilterButtons() {
        filterAll.setSelected("all".equals(currentCategory));
        filterMale.setSelected("male".equals(currentCategory));
        filterFemale.setSelected("female".equals(currentCategory));
    }

    private void listenForPosts() {
        swipeRefreshLayout.setRefreshing(true);

        if (postsListener != null) {
            postsListener.remove();
        }
        
        // Clear list to avoid duplicates on reload
        postList.clear();
        adapter.notifyDataSetChanged();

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

            if (snapshots != null) {
                for (DocumentChange dc : snapshots.getDocumentChanges()) {
                    QueryDocumentSnapshot doc = dc.getDocument();
                    Post post = doc.toObject(Post.class);
                    post.setPostId(doc.getId());

                    // Filter blocked users
                    if (blockedUserIds.contains(post.getUserId())) {
                        continue;
                    }

                    // Strict Gender Filtering
                    // If user selected "all", they see "all" posts.
                    // If user selected "male", they see "male" posts.
                    // If user selected "female", they see "female" posts.
                    
                    // BUT, request says:
                    // "if male only male can see the post and if female then only female can see the post"
                    // This implies ACCESS CONTROL, not just filtering.
                    // If a post is categorized as "female", only "female" users should see it.
                    // If a post is categorized as "male", only "male" users should see it.
                    // If a post is categorized as "all", everyone can see it.
                    
                    String postCategory = post.getCategory();
                    if (postCategory != null) {
                        if (postCategory.equals("male") && !currentUserGender.equalsIgnoreCase("male")) {
                            continue; // Current user is NOT male, so cannot see male posts
                        }
                        if (postCategory.equals("female") && !currentUserGender.equalsIgnoreCase("female")) {
                            continue; // Current user is NOT female, so cannot see female posts
                        }
                    }

                    int index = findPostIndexById(post.getPostId());

                    switch (dc.getType()) {
                        case ADDED:
                            if (index == -1) {
                                postList.add(post); // Just add to end, sorting is by query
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
                adapter.notifyDataSetChanged();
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
        if (currentUserGender.isEmpty()) {
            fetchCurrentUserGender();
        } else {
            loadBlockedUsers();
        }
    }
}
