package com.mohitt.camverz;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.hdodenhof.circleimageview.CircleImageView;

public class ProfileActivity extends AppCompatActivity {

    private CircleImageView profileImageView;
    private EditText profileName, bio;
    private TextView profileDetails, userId, followersCount, followingCount;
    private ImageView editNameIcon, editBioIcon, genderIcon;
    private RecyclerView postsRecyclerView;
    private SwipeRefreshLayout swipeRefreshLayout;
    private Button followButton, messageButton;
    private LinearLayout otherUserActionsLayout;

    private FirebaseFirestore db;
    private String visitedUserId;
    private String currentUserId;

    private final String[] avatars = {"av1", "av2", "av3", "av4"};
    private List<Post> postList;
    private ProfilePostAdapter postAdapter; // Using the correct adapter
    private boolean isUpdating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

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
        postsRecyclerView = findViewById(R.id.posts_recycler_view);
        swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);
        followersCount = findViewById(R.id.followers_count);
        followingCount = findViewById(R.id.following_count);
        followButton = findViewById(R.id.follow_button);
        messageButton = findViewById(R.id.message_button);
        otherUserActionsLayout = findViewById(R.id.other_user_actions_layout);

        db = FirebaseFirestore.getInstance();
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();

        if (currentUser != null) {
            currentUserId = currentUser.getUid();
            visitedUserId = getIntent().getStringExtra("userId");
            if (visitedUserId == null || visitedUserId.isEmpty()) {
                visitedUserId = currentUserId;
            }
        } else {
            Toast.makeText(this, "User not logged in.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupUI();

        if (!isUpdating) {
            loadData();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("isUpdating", isUpdating);
    }

    private void setupUI() {
        if (!currentUserId.equals(visitedUserId)) {
            editNameIcon.setVisibility(View.GONE);
            editBioIcon.setVisibility(View.GONE);
            profileImageView.setClickable(false);
            otherUserActionsLayout.setVisibility(View.VISIBLE);

            followButton.setOnClickListener(v -> followUser());
            messageButton.setOnClickListener(v -> {
                Intent intent = new Intent(ProfileActivity.this, ChatActivity.class);
                intent.putExtra("userId", visitedUserId);
                startActivity(intent);
            });
        } else {
            otherUserActionsLayout.setVisibility(View.GONE);
            profileName.setEnabled(false);
            bio.setEnabled(false);
        }

        swipeRefreshLayout.setOnRefreshListener(this::loadData);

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

    private void followUser() {
        setUpdatingState(true);
        if (followButton.getText().toString().equalsIgnoreCase("Follow")) {
            db.collection("users").document(currentUserId).update("following", FieldValue.arrayUnion(visitedUserId));
            db.collection("users").document(visitedUserId).update("followers", FieldValue.arrayUnion(currentUserId))
                    .addOnCompleteListener(task -> {
                        setUpdatingState(false);
                        if (task.isSuccessful()) {
                            followButton.setText("Following");
                        }
                    });
        } else {
            db.collection("users").document(currentUserId).update("following", FieldValue.arrayRemove(visitedUserId));
            db.collection("users").document(visitedUserId).update("followers", FieldValue.arrayRemove(currentUserId))
                    .addOnCompleteListener(task -> {
                        setUpdatingState(false);
                        if (task.isSuccessful()) {
                            followButton.setText("Follow");
                        }
                    });
        }
    }

    private void showAvatarDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Choose Avatar");
        builder.setItems(avatars, (dialog, which) -> {
            String selectedAvatar = avatars[which];
            updateProfile("avatar", selectedAvatar);
        });
        builder.show();
    }

    private void loadData() {
        setLoadingState(true);
        db.collection("users").document(visitedUserId).get()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        DocumentSnapshot document = task.getResult();
                        if (document != null && document.exists()) {
                            User user = document.toObject(User.class);
                            if (user != null) {
                                profileName.setText(user.getName());
                                bio.setText(user.getBio());
                                profileDetails.setText(String.format("%d, %s", getAge(user.getDob()), user.getCity()));

                                String customId = user.getCustomId();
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

                                followersCount.setText(String.valueOf(user.getFollowers().size()));
                                followingCount.setText(String.valueOf(user.getFollowing().size()));

                                if (user.getFollowers().contains(currentUserId)) {
                                    followButton.setText("Following");
                                } else {
                                    followButton.setText("Follow");
                                }

                                if ("male".equalsIgnoreCase(user.getGender())) {
                                    genderIcon.setImageResource(R.drawable.ic_male_blue);
                                } else if ("female".equalsIgnoreCase(user.getGender())) {
                                    genderIcon.setImageResource(R.drawable.ic_female_pink);
                                } else {
                                    genderIcon.setVisibility(View.GONE);
                                }

                                String avatarName = user.getAvatar();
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
                        }
                        loadUserPosts();
                    } else {
                        setLoadingState(false);
                        Toast.makeText(this, "Failed to load profile.", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void loadUserPosts() {
        if (postAdapter == null) {
            postList = new ArrayList<>();
            postsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
            postAdapter = new ProfilePostAdapter(this, postList); // Using the correct adapter
            postsRecyclerView.setAdapter(postAdapter);
        }

        db.collection("posts").whereEqualTo("userId", visitedUserId).orderBy("timestamp", Query.Direction.DESCENDING).get()
                .addOnCompleteListener(task -> {
                    setLoadingState(false);
                    if (task.isSuccessful()) {
                        postList.clear();
                        QuerySnapshot queryDocumentSnapshots = task.getResult();
                        if (queryDocumentSnapshots != null) {
                            for (DocumentSnapshot doc : queryDocumentSnapshots.getDocuments()) {
                                Post post = doc.toObject(Post.class);
                                postList.add(post);
                            }
                            postAdapter.notifyDataSetChanged();
                        }
                    }
                });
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
}
