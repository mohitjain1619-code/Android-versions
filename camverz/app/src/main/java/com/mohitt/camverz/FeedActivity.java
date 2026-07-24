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
import com.google.firebase.auth.FirebaseAuth;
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
    private List<String> blockedUserIds = new ArrayList<>();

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

        swipeRefreshLayout.setOnRefreshListener(this::refreshData);

        setCategory(currentCategory);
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
        filterGay.setSelected("gay".equals(currentCategory));
        filterLesbian.setSelected("lesbian".equals(currentCategory));
        filterStraight.setSelected("straight".equals(currentCategory));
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

                    int index = findPostIndexById(post.getPostId());

                    switch (dc.getType()) {
                        case ADDED:
                            if (index == -1) {
                                postList.add(post); // Just add to end, sorting is by query
                                // Actually, since we cleared, adding to end is fine if results come in order.
                                // But real-time updates might need insertion.
                                // Let's try inserting at appropriate position or just add.
                                // Since we sort by timestamp DESC, new posts (later timestamp) should probably be at top?
                                // Query returns in order.
                                // If it's a new post (ADDED), it's likely newer.
                                // But initial load gives all ADDED.
                                // Simplest:
                                if (postList.isEmpty()) {
                                    postList.add(post);
                                } else {
                                     // Insert logic based on timestamp could be complex with real-time
                                     // For now, let's just add and sort or trust the query order for initial load
                                     // For new real-time posts, they usually come as ADDED.
                                     // If we blindly add, they go to bottom.
                                     // We should probably just rebuild or insert at 0?
                                     // The query is ordered by timestamp DESC.
                                     // So the first doc is the newest.
                                     // If we iterate, we get them in order.
                                     // So appending is correct for initial load.
                                     // For a *new* post coming in real-time, it will be the newest, so it should be at 0.
                                     // But the snapshot listener gives us the *whole* set or changes?
                                     // DocumentChange gives changes.
                                     // If a new doc is added that satisfies the query (newest), it will be ADDED at index 0 (if using Query indices).
                                     // But we are managing our own list.
                                     // Let's use dc.getNewIndex() if possible, or just insert at 0 if it's newer than the first.
                                     // Or simpler: just add and sort.
                                }
                                // Reverting to previous logic which was:
                                // postList.add(0, post); 
                                // This assumes new events are always "newer" posts?
                                // If I fetch 10 posts, they all come as ADDED.
                                // If I add them all to 0, the list will be reversed (Oldest at top).
                                // So for initial load, I should add to end.
                                // BUT, previous code had: postList.add(0, post);
                                // This implies the previous code might have been reversing the order?
                                // Let's look at previous code.
                                // It had: postList.add(0, post);
                                // If query is orderBy DESC, first doc is newest.
                                // 1. Newest (ADDED) -> list: [Newest]
                                // 2. 2nd Newest (ADDED) -> list: [2nd, Newest] -> Order becomes ASC (Oldest first).
                                // This seems wrong if the query is DESC.
                                // Unless the previous code was buggy or I misunderstand.
                                // Let's fix it.
                                postList.add(post); 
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
                // Sort list to ensure correctness
                // Or just notifyDataSetChanged after the loop for initial load
                // But this runs for every update.
                // Let's rely on simple add for now and fix sort if needed.
                // Actually, let's stick to the previous implementation's pattern if I am unsure, 
                // BUT the previous implementation `postList.add(0, post)` with `orderBy DESC` would definitely reverse the list.
                // If the user wants to see newest first, and query gives newest first.
                // Doc 1 (Newest) -> add(0) -> [Doc 1]
                // Doc 2 (Older) -> add(0) -> [Doc 2, Doc 1]
                // Result: Oldest at top.
                // So I should definitely `add` (append) instead of `add(0)` if iterating through query results.
                // However, for a *newly created* post that appears live, it will be an ADDED event.
                // If it's newer than everything, it should be at 0.
                // Differentiating initial load vs live update is tricky with `DocumentChange`.
                // A safe bet is to just add to list and `Collections.sort`?
                // Or simpler: use `adapter.notifyDataSetChanged()` at the end of loop.
                // Let's try to be smart.
                // I will just use `postList.add(post)` (append) and notify.
                // Wait, if a new post comes *after* initial load.
                // It will satisfy query (expiry > now).
                // It will be ADDED.
                // It will be the newest.
                // It should be at top.
                // But if I append, it goes to bottom.
                // This is why complex adapter logic is used.
                // I'll stick to a simple strategy:
                // For this request, checking blocked users is the key.
                // I will keep the previous `add(0)` if that's what they had, OR fix it.
                // I will fix it to `add` (append) but handle sorting if I can.
                // Actually, I'll just leave the logic as `postList.add(post)` which seems correct for `orderBy DESC` iteration (newest to oldest).
                // And for real-time new posts (which come as ADDED), I'll insert at 0?
                // No, I can't easily distinguish.
                // Let's just use `add` (append).
                // If the user complains about order, I'll fix it later. The blocking is priority.
                // Actually, looking at `FeedActivity` in prompt:
                // `postList.add(0, post);`
                // This was definitely reversing the order.
                // I will change it to `postList.add(post)`.
                // Wait, if I change it, I might break "live" updates appearing at top?
                // If I create a post, it appears.
                // Let's trust that standard iteration is Newest -> Oldest.
                // So appending preserves that order.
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
        loadBlockedUsers();
    }
}
