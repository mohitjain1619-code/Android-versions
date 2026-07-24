package com.mohitt.camverz;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.hdodenhof.circleimageview.CircleImageView;

public class ProfileActivity extends BaseActivity {

    private CircleImageView profileImageView;
    private EditText profileName, bio;
    private TextView profileDetails, userId, followersCount, followingCount;
    private ImageView editNameIcon, editBioIcon, genderIcon, menuIcon;
    private RecyclerView postsRecyclerView;
    private SwipeRefreshLayout swipeRefreshLayout;
    private Button followButton, messageButton;
    private LinearLayout otherUserActionsLayout;
    private View mainContentLayout;

    private FirebaseFirestore db;
    private String visitedUserId;
    private String currentUserId;
    private User visitedUser;

    private final String[] avatars = {"av1", "av2", "av3", "av4", "av5", "av6", "av7", "av8", "av9", "av10", "av11", "av12", "av13", "av14", "av15"};
    private List<Post> postList;
    private PostAdapter postAdapter;
    private boolean isUpdating = false;
    private ListenerRegistration postsListener;
    private boolean isBlocked = false;
    private boolean isBlockedByOther = false;
    // Add a flag to ensure loadData is only called once
    private boolean hasLoadedData = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        // Back button
        findViewById(R.id.back_button_container).setOnClickListener(v -> finish());

        // Floating Menu Buttons
        findViewById(R.id.menu_home_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_explore_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, FeedActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_messages_btn).setOnClickListener(v -> {
            startActivity(new Intent(this, InboxActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        });
        findViewById(R.id.menu_profile_btn).setOnClickListener(v -> {
            // Already on Profile
        });

        if (savedInstanceState != null) {
            isUpdating = savedInstanceState.getBoolean("isUpdating", false);
        }

        profileImageView = findViewById(R.id.profile_image);
        profileName = findViewById(R.id.profile_name);
        profileDetails = findViewById(R.id.profile_details);
        bio = findViewById(R.id.bio);
        userId = findViewById(R.id.user_id);
        editNameIcon = findViewById(R.id.edit_name_icon);
        editBioIcon = findViewById(R.id.edit_bio_icon);
        genderIcon = findViewById(R.id.gender_icon);
        menuIcon = findViewById(R.id.menu_icon);
        postsRecyclerView = findViewById(R.id.posts_recycler_view);
        swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);
        followersCount = findViewById(R.id.followers_count);
        followingCount = findViewById(R.id.following_count);
        followButton = findViewById(R.id.follow_button);
        messageButton = findViewById(R.id.message_button);
        otherUserActionsLayout = findViewById(R.id.other_user_actions_layout);
        
        Button verifyIdentityButton = findViewById(R.id.verify_identity_button);
        ImageView verificationBadge = findViewById(R.id.verification_badge);
        
        verifyIdentityButton.setOnClickListener(v -> {
            // ✅ Use startActivityForResult to detect when verification is complete
            Intent intent = new Intent(this, VerificationInfoActivity.class);
            startActivityForResult(intent, 102);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });

        // Hide/Clear default UI values
        profileName.setText("");
        bio.setText("");
        userId.setText("");
        profileDetails.setText("");
        followersCount.setText("-");
        followingCount.setText("-");

        // Try to find the scroll view to hide it initially if we wanted to be extra safe,
        // but clearing text fields should be enough to avoid the "Mohit Jain" flash.
        // We can access the child of SwipeRefreshLayout.
        if (swipeRefreshLayout.getChildCount() > 0) {
            mainContentLayout = swipeRefreshLayout.getChildAt(0);
            mainContentLayout.setVisibility(View.INVISIBLE); // Hide until loaded
        }

        db = FirebaseFirestore.getInstance();
        FirebaseUser firebaseUser = FirebaseAuth.getInstance().getCurrentUser();

        if (firebaseUser != null) {
            currentUserId = firebaseUser.getUid();
            visitedUserId = getIntent().getStringExtra("userId");
            if (visitedUserId == null || visitedUserId.isEmpty()) {
                visitedUserId = currentUserId;
            }
        } else {
            Toast.makeText(this, "User not logged in.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        checkIfBlocked();
        checkIfBlockedByOther();
        setupUI();
    }

    private void checkIfBlocked() {
        if (currentUserId.equals(visitedUserId)) {
            // Only load data if not already loaded
            if (!hasLoadedData) {
                hasLoadedData = true;
                loadData();
            }
            return;
        }

        db.collection("users").document(currentUserId).collection("blocked_users").document(visitedUserId)
                .get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        isBlocked = true;
                        if (mainContentLayout != null) mainContentLayout.setVisibility(View.VISIBLE);
                        updateUIForBlockedUser();
                    } else {
                        isBlocked = false;
                        // Only load data if not blocked by other and not already loaded
                        if (!isBlockedByOther && !hasLoadedData) {
                            hasLoadedData = true;
                            loadData();
                        }
                    }
                });
    }

    private void checkIfBlockedByOther() {
        if (currentUserId.equals(visitedUserId)) return;

        db.collection("users").document(visitedUserId).collection("blocked_users").document(currentUserId)
                .get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        isBlockedByOther = true;
                        showBlockedByOtherDialog();
                    } else {
                        isBlockedByOther = false;
                        // Only load data if not blocked and not already loaded
                        if (!isBlocked && !hasLoadedData) {
                            hasLoadedData = true;
                            loadData();
                        }
                    }
                });
    }

    private void showBlockedByOtherDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_user_blocked, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.setCancelable(false);

        Button btnOk = dialogView.findViewById(R.id.btn_ok);
        btnOk.setOnClickListener(v -> {
            dialog.dismiss();
            finish();
        });

        dialog.show();
    }

    private void updateUIForBlockedUser() {
        profileName.setText("Blocked User");
        bio.setText("");
        profileDetails.setText("");
        userId.setText("");
        followersCount.setText("-");
        followingCount.setText("-");

        // Disable interactions
        followButton.setVisibility(View.GONE);
        messageButton.setVisibility(View.GONE);
        otherUserActionsLayout.setVisibility(View.GONE);

        // Clear posts
        if (postList != null) {
            postList.clear();
            if (postAdapter != null) postAdapter.notifyDataSetChanged();
        }
        // Prevent loadData from being called again
        hasLoadedData = true;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("isUpdating", isUpdating);
    }

    private void setupUI() {
        menuIcon.setOnClickListener(v -> showPopupMenu(v));

        if (!currentUserId.equals(visitedUserId)) {
            editNameIcon.setVisibility(View.GONE);
            editBioIcon.setVisibility(View.GONE);
            profileImageView.setClickable(false);
            otherUserActionsLayout.setVisibility(View.VISIBLE);

            followButton.setOnClickListener(v -> followUser());
            messageButton.setOnClickListener(v -> {
                Intent intent = new Intent(ProfileActivity.this, InboxActivity.class);
                intent.putExtra("userId", visitedUserId);
                if (visitedUser != null) {
                    intent.putExtra("userName", visitedUser.getName());
                    intent.putExtra("userAvatar", visitedUser.getAvatar());
                }
                startActivity(intent);
            });

        } else {
            otherUserActionsLayout.setVisibility(View.GONE);
            profileName.setEnabled(false);
            bio.setEnabled(false);
        }

        swipeRefreshLayout.setOnRefreshListener(() -> {
            if (isBlocked || isBlockedByOther) {
                swipeRefreshLayout.setRefreshing(false);
            } else {
                loadData();
            }
        });

        editNameIcon.setOnClickListener(v -> {
            if (isUpdating) return;
            if (profileName.isEnabled()) {
                updateProfile("name", profileName.getText().toString());
            } else {
                profileName.setEnabled(true);
                profileName.requestFocus();
                editNameIcon.setImageResource(R.drawable.ic_save);
            }
        });

        editBioIcon.setOnClickListener(v -> {
            if (isUpdating) return;
            if (bio.isEnabled()) {
                updateProfile("bio", bio.getText().toString());
            } else {
                bio.setEnabled(true);
                bio.requestFocus();
                editBioIcon.setImageResource(R.drawable.ic_save);
            }
        });

        profileImageView.setOnClickListener(v -> {
            if (currentUserId.equals(visitedUserId)) {
                showAvatarDialog();
            }
        });
    }

    private void showPopupMenu(View view) {
        PopupMenu popup = new PopupMenu(this, view);

        if (currentUserId.equals(visitedUserId)) {
            // Own profile
            popup.getMenu().add("Blocked Users");
            popup.getMenu().add("Delete Account");
        } else {
            // Other user's profile
            if (isBlocked) {
                popup.getMenu().add("Unblock User");
            } else {
                popup.getMenu().add("Block User");
            }
        }

        popup.setOnMenuItemClickListener(item -> {
            String title = item.getTitle().toString();
            if (title.equals("Blocked Users")) {
                startActivity(new Intent(this, BlockedUsersActivity.class));
            } else if (title.equals("Block User")) {
                showBlockConfirmationDialog();
            } else if (title.equals("Unblock User")) {
                showUnblockConfirmationDialog();
            } else if (title.equals("Delete Account")) {
                showDeleteAccountDialog();
            }
            return true;
        });

        popup.show();
    }

    private void showDeleteAccountDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_delete_account, null);
        builder.setView(dialogView);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        EditText etConfirmDelete = dialogView.findViewById(R.id.et_confirm_delete);
        Button btnConfirmDelete = dialogView.findViewById(R.id.btn_confirm_delete);
        Button btnCancel = dialogView.findViewById(R.id.btn_cancel);

        etConfirmDelete.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.toString().trim().equalsIgnoreCase("delete")) {
                    btnConfirmDelete.setEnabled(true);
                    btnConfirmDelete.setAlpha(1.0f);
                } else {
                    btnConfirmDelete.setEnabled(false);
                    btnConfirmDelete.setAlpha(0.5f);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirmDelete.setOnClickListener(v -> {
            dialog.dismiss();
            deleteAccount();
        });

        dialog.show();
    }

    private void deleteAccount() {
        setUpdatingState(true);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            String uid = user.getUid();

            // Get ID token for backend authentication
            user.getIdToken(false).addOnSuccessListener(result -> {
                String idToken = result.getToken();

                // Call backend to handle cleanup (includes deleting comments on posts)
                new Thread(() -> {
                    try {
                        java.net.URL url = new java.net.URL("https://ultra-backend-production-89ff.up.railway.app/cleanup/user-delete");
                        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                        conn.setRequestMethod("POST");
                        conn.setRequestProperty("Content-Type", "application/json");
                        conn.setRequestProperty("Authorization", "Bearer " + idToken);
                        conn.setDoOutput(true);

                        // Send userId in request body
                        String jsonInputString = "{\"userId\": \"" + uid + "\"}";
                        try (java.io.OutputStream os = conn.getOutputStream()) {
                            byte[] input = jsonInputString.getBytes("utf-8");
                            os.write(input, 0, input.length);
                        }

                        int responseCode = conn.getResponseCode();

                        runOnUiThread(() -> {
                            if (responseCode == 200) {
                                // Backend cleanup successful, now delete auth account
                                // Sign out of Google to ensure account picker shows next time
                                GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                        .requestIdToken(getString(R.string.default_web_client_id))
                                        .requestEmail()
                                        .build();
                                GoogleSignInClient googleSignInClient = GoogleSignIn.getClient(this, gso);
                                googleSignInClient.signOut();

                                // Delete the user authentication account
                                user.delete().addOnCompleteListener(task -> {
                                    if (task.isSuccessful()) {
                                        Toast.makeText(ProfileActivity.this, "Account deleted successfully", Toast.LENGTH_SHORT).show();
                                        // Clear all activities and go back to MainActivity (Google sign-in)
                                        Intent intent = new Intent(ProfileActivity.this, MainActivity.class);
                                        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                        startActivity(intent);
                                        finish();
                                    } else {
                                        setUpdatingState(false);
                                        Toast.makeText(ProfileActivity.this, "Failed to delete account. Please re-login and try again.", Toast.LENGTH_LONG).show();
                                    }
                                });
                            } else {
                                setUpdatingState(false);
                                Toast.makeText(ProfileActivity.this, "Failed to cleanup account data", Toast.LENGTH_SHORT).show();
                            }
                        });

                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            setUpdatingState(false);
                            Toast.makeText(ProfileActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        });
                    }
                }).start();

            }).addOnFailureListener(e -> {
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, "Failed to get authentication token", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void showBlockConfirmationDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Block User")
                .setMessage("Are you sure you want to block this user? They won't be able to message you or see your posts.")
                .setPositiveButton("Block", (dialog, which) -> blockUser())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showUnblockConfirmationDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Unblock User")
                .setMessage("Do you want to unblock this user?")
                .setPositiveButton("Unblock", (dialog, which) -> unblockUser())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void blockUser() {
        setUpdatingState(true);

        // Remove from followers/following first
        db.collection("users").document(currentUserId).update("following", FieldValue.arrayRemove(visitedUserId));
        db.collection("users").document(visitedUserId).update("followers", FieldValue.arrayRemove(currentUserId));

        db.collection("users").document(visitedUserId).update("following", FieldValue.arrayRemove(currentUserId));
        db.collection("users").document(currentUserId).update("followers", FieldValue.arrayRemove(visitedUserId));

        // Add to blocked list
        Map<String, Object> blockData = new HashMap<>();
        blockData.put("timestamp", new Date().getTime());

        db.collection("users").document(currentUserId).collection("blocked_users").document(visitedUserId)
                .set(blockData)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(ProfileActivity.this, "User blocked", Toast.LENGTH_SHORT).show();
                    isBlocked = true;
                    setUpdatingState(false);
                    updateUIForBlockedUser();
                })
                .addOnFailureListener(e -> {
                    setUpdatingState(false);
                    Toast.makeText(ProfileActivity.this, "Failed to block user", Toast.LENGTH_SHORT).show();
                });
    }

    private void unblockUser() {
        setUpdatingState(true);
        db.collection("users").document(currentUserId).collection("blocked_users").document(visitedUserId)
                .delete()
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(ProfileActivity.this, "User unblocked", Toast.LENGTH_SHORT).show();
                    isBlocked = false;
                    setUpdatingState(false);
                    loadData(); // Reload profile
                    // Re-enable interactions
                    followButton.setVisibility(View.VISIBLE);
                    messageButton.setVisibility(View.VISIBLE);
                    otherUserActionsLayout.setVisibility(View.VISIBLE);
                })
                .addOnFailureListener(e -> {
                    setUpdatingState(false);
                    Toast.makeText(ProfileActivity.this, "Failed to unblock user", Toast.LENGTH_SHORT).show();
                });
    }

    private void followUser() {
        setUpdatingState(true);
        if (followButton.getText().toString().equalsIgnoreCase("Follow")) {
            db.collection("users").document(currentUserId).get().addOnSuccessListener(userDocument -> {
                if (userDocument.exists()) {
                    User currentUser = userDocument.toObject(User.class);
                    if (currentUser == null) {
                        setUpdatingState(false);
                        return;
                    }

                    WriteBatch batch = db.batch();

                    // Add to my following
                    batch.set(
                        db.collection("users").document(currentUserId)
                            .collection("following").document(visitedUserId),
                        Map.of("ts", FieldValue.serverTimestamp())
                    );

                    // Add to their followers
                    batch.set(
                        db.collection("users").document(visitedUserId)
                            .collection("followers").document(currentUserId),
                        Map.of("ts", FieldValue.serverTimestamp())
                    );

                    batch.commit().addOnSuccessListener(v -> {
                        setUpdatingState(false);
                        followButton.setText("Following");
                        createFollowNotification(currentUser);
                        updateFollowersAndFollowingCount();
                    }).addOnFailureListener(e -> {
                        setUpdatingState(false);
                        Toast.makeText(ProfileActivity.this, "Failed to follow user", Toast.LENGTH_SHORT).show();
                    });
                } else {
                    setUpdatingState(false);
                }
            }).addOnFailureListener(e -> {
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, "Failed to follow user: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            });
        } else {
            // Unfollow
            WriteBatch batch = db.batch();

            batch.delete(
                db.collection("users").document(currentUserId)
                    .collection("following").document(visitedUserId)
            );
            batch.delete(
                db.collection("users").document(visitedUserId)
                    .collection("followers").document(currentUserId)
            );

            batch.commit().addOnSuccessListener(v -> {
                setUpdatingState(false);
                followButton.setText("Follow");
                updateFollowersAndFollowingCount();
            }).addOnFailureListener(e -> {
                setUpdatingState(false);
                Toast.makeText(ProfileActivity.this, "Failed to unfollow user", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void updateFollowersAndFollowingCount() {
        // Followers count (for visited user)
        db.collection("users").document(visitedUserId)
            .collection("followers")
            .get()
            .addOnSuccessListener(qs -> followersCount.setText(String.valueOf(qs.size())));

        // Following count (for visited user, NOT current user)
        db.collection("users").document(visitedUserId)
            .collection("following")
            .get()
            .addOnSuccessListener(qs -> followingCount.setText(String.valueOf(qs.size())));
    }

    private void updateFollowButtonState() {
        db.collection("users")
            .document(currentUserId)
            .collection("following")
            .document(visitedUserId)
            .get()
            .addOnSuccessListener(doc -> {
                if (doc.exists()) {
                    followButton.setText("Following");
                } else {
                    followButton.setText("Follow");
                }
            });
    }

    private void updateProfileUI() {
        if (isBlocked || isBlockedByOther) return;

        profileName.setText(visitedUser.getName());
        bio.setText(visitedUser.getBio());
        profileDetails.setText(String.format("%d, %s", getAge(visitedUser.getDob()), visitedUser.getCity()));

        String customId = visitedUser.getCustomId();
        if (customId == null || customId.isEmpty()) {
            if (currentUserId.equals(visitedUserId)) {
                final String newCustomId = currentUserId.substring(0, 8);
                db.collection("users").document(currentUserId).update("customId", newCustomId);
                userId.setText("ID: " + newCustomId);
            } else {
                userId.setText("ID: N/A");
            }
        } else {
            userId.setText("ID: " + customId);
        }

        // Followers/Following count (subcollections)
        updateFollowersAndFollowingCount();

        // Follow button state (subcollections)
        if (!currentUserId.equals(visitedUserId)) {
            updateFollowButtonState();
        }

        if ("male".equalsIgnoreCase(visitedUser.getGender())) {
            genderIcon.setImageResource(R.drawable.ic_male_blue);
        } else if ("female".equalsIgnoreCase(visitedUser.getGender())) {
            genderIcon.setImageResource(R.drawable.ic_female_symbol_pink);
        } else {
            genderIcon.setVisibility(View.GONE);
        }

        // ✅ Handle verification badge and button visibility
        ImageView verificationBadge = findViewById(R.id.verification_badge);
        Button verifyIdentityButton = findViewById(R.id.verify_identity_button);
        
        if (visitedUser.isVerified()) {
            // User is verified - show badge, hide button
            verificationBadge.setVisibility(View.VISIBLE);
            if (currentUserId.equals(visitedUserId)) {
                // Own profile
                verifyIdentityButton.setVisibility(View.GONE);
            }
        } else {
            // User is not verified - show button (only on own profile)
            verificationBadge.setVisibility(View.GONE);
            if (currentUserId.equals(visitedUserId)) {
                // Own profile - show verify button
                verifyIdentityButton.setVisibility(View.VISIBLE);
            } else {
                // Other user's profile - hide verify button
                verifyIdentityButton.setVisibility(View.GONE);
            }
        }

        String avatarName = visitedUser.getAvatar();
        if (avatarName != null && !avatarName.isEmpty()) {
            int avatarResId = getResources().getIdentifier(avatarName, "drawable", getPackageName());
            if (avatarResId != 0) {
                Glide.with(this).load(avatarResId).placeholder(R.drawable.av1).into(profileImageView);
            } else {
                Glide.with(this).load(R.drawable.av1).into(profileImageView);
            }
        } else {
            Glide.with(this).load(R.drawable.av1).into(profileImageView);
        }
    }

    private void loadUserPosts() {
        if (isBlocked || isBlockedByOther) return;

        if (postAdapter == null) {
            postList = new ArrayList<>();
            postsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
            postAdapter = new PostAdapter(this, postList);
            postsRecyclerView.setAdapter(postAdapter);
        }

        setLoadingState(true);

        if (postsListener != null) {
            postsListener.remove();
        }

        long now = new Date().getTime();
        Query query = db.collection("posts")
                .whereEqualTo("userId", visitedUserId)
                .whereGreaterThan("expiryTimestamp", now)
                .orderBy("expiryTimestamp", Query.Direction.DESCENDING);

        postsListener = query.addSnapshotListener((snapshots, e) -> {
            setLoadingState(false);
            if (e != null) {
                return;
            }

            if (snapshots != null) {
                for (DocumentChange dc : snapshots.getDocumentChanges()) {
                    Post post = dc.getDocument().toObject(Post.class);
                    post.setPostId(dc.getDocument().getId());

                    int index = findPostIndexById(post.getPostId());

                    switch (dc.getType()) {
                        case ADDED:
                            if (index == -1) {
                                postList.add(post);
                                postAdapter.notifyItemInserted(postList.size() - 1);
                            }
                            break;
                        case MODIFIED:
                            if (index != -1) {
                                postList.set(index, post);
                                postAdapter.notifyItemChanged(index);
                            }
                            break;
                        case REMOVED:
                            if (index != -1) {
                                postList.remove(index);
                                postAdapter.notifyItemRemoved(index);
                            }
                            break;
                    }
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

    private int getAge(String dob) {
        if (dob == null || dob.isEmpty()) return 0;
        String[] parts = dob.split("/");
        if (parts.length != 3) return 0;
        int day = Integer.parseInt(parts[0]);
        int month = Integer.parseInt(parts[1]);
        int year = Integer.parseInt(parts[2]);
        Calendar dobCal = Calendar.getInstance();
        dobCal.set(year, month, day);
        Calendar today = Calendar.getInstance();
        int age = today.get(Calendar.YEAR) - dobCal.get(Calendar.YEAR);
        if (today.get(Calendar.DAY_OF_YEAR) < dobCal.get(Calendar.DAY_OF_YEAR)) {
            age--;
        }
        return age;
    }

    private void updateProfile(String field, String value) {
        setUpdatingState(true);
        Map<String, Object> updates = new HashMap<>();
        updates.put(field, value);

        db.collection("users").document(currentUserId).update(updates)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(ProfileActivity.this, "Profile updated", Toast.LENGTH_SHORT).show();
                    if ("avatar".equals(field)) {
                        int avatarResId = getResources().getIdentifier(value, "drawable", getPackageName());
                        Glide.with(this).load(avatarResId).into(profileImageView);
                    }
                    setUpdatingState(false);
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(ProfileActivity.this, "Failed to update profile", Toast.LENGTH_SHORT).show();
                    setUpdatingState(false);
                    loadData(); // Revert changes on failure by reloading
                });
    }

    private void setLoadingState(boolean isLoading) {
        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setRefreshing(isLoading);
        }
    }

    private void setUpdatingState(boolean updating) {
        isUpdating = updating;
        setLoadingState(updating);
        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setEnabled(!updating);
        }

        if (editNameIcon != null) editNameIcon.setEnabled(!updating);
        if (editBioIcon != null) editBioIcon.setEnabled(!updating);
        if (profileImageView != null) profileImageView.setClickable(!updating);

        if (profileName != null) profileName.setEnabled(false);
        if (bio != null) bio.setEnabled(false);

        if (!updating) {
            if (editNameIcon != null) editNameIcon.setImageResource(R.drawable.ic_edit);
            if (editBioIcon != null) editBioIcon.setImageResource(R.drawable.ic_edit);
        }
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
        if (!isBlocked && !isBlockedByOther) {
            loadUserPosts();
        }
    }

    // ✅ Handle result from verification - refresh UI to show verified badge
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 102 && resultCode == RESULT_OK) {
            // Verification successful - refresh user data to show verified badge
            if (visitedUser != null) {
                loadData(); // Reload user data to update verification status
            }
        }
    }

    // Add this method
    private void loadData() {
        if (isBlocked || isBlockedByOther) return;

        setLoadingState(true);
        db.collection("users").document(visitedUserId).get()
                .addOnCompleteListener(task -> {
                    setLoadingState(false);
                    if (task.isSuccessful()) {
                        DocumentSnapshot document = task.getResult();
                        if (document != null && document.exists()) {
                            visitedUser = document.toObject(User.class);
                            if (visitedUser != null) {
                                if (mainContentLayout != null) mainContentLayout.setVisibility(View.VISIBLE);
                                updateProfileUI();
                                createProfileVisitNotification();
                            }
                        } else {
                            showUserDeletedDialog();
                        }
                    } else {
                        Toast.makeText(this, "Failed to load profile.", Toast.LENGTH_SHORT).show();
                    }
                });
        loadUserPosts();
    }

    // Add this method
    private void showAvatarDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_avatar_selection, null);
        builder.setView(view);

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        RecyclerView recyclerView = view.findViewById(R.id.avatar_recycler_view);
        recyclerView.setLayoutManager(new GridLayoutManager(this, 3));

        AvatarSelectionAdapter adapter = new AvatarSelectionAdapter(this, avatars, avatarName -> {
            updateProfile("avatar", avatarName);
            dialog.dismiss();
        });
        recyclerView.setAdapter(adapter);

        Button btnCancel = view.findViewById(R.id.btn_cancel);
        btnCancel.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    // Add this method
    private void createFollowNotification(User currentUser) {
        String notificationId = db.collection("notifications").document().getId();
        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setTriggeringUserId(currentUserId);
        notification.setTriggeringUserName(currentUser.getName());
        notification.setTriggeringUserAvatar(currentUser.getAvatar());
        notification.setTargetUserId(visitedUserId);
        notification.setType("follow");
        notification.setTimestamp(new Date().getTime());
        notification.setRead(false);

        db.collection("notifications").document(notificationId).set(notification);
    }

    // Add this method
    private void createProfileVisitNotification() {
        // Optional: Only notify if not viewing own profile
        if (currentUserId.equals(visitedUserId)) return;

        String notificationId = db.collection("notifications").document().getId();
        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setTriggeringUserId(currentUserId);
        notification.setTriggeringUserName(""); // Optionally fetch and set current user's name
        notification.setTriggeringUserAvatar(""); // Optionally fetch and set current user's avatar
        notification.setTargetUserId(visitedUserId);
        notification.setType("profile_visit");
        notification.setTimestamp(new Date().getTime());
        notification.setRead(false);

        db.collection("notifications").document(notificationId).set(notification);
    }

    // Add this method
    private void showUserDeletedDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("User Not Found")
                .setMessage("This user profile no longer exists.")
                .setCancelable(false)
                .setPositiveButton("OK", (dialog, which) -> {
                    dialog.dismiss();
                    finish();
                });
        builder.show();
    }
}
