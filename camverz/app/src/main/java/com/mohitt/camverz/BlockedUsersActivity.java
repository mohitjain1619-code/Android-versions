package com.mohitt.camverz;

import android.os.Bundle;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.List;

public class BlockedUsersActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private BlockedUserAdapter adapter;
    private List<User> blockedUsers;
    private FirebaseFirestore db;
    private String currentUserId;
    private ImageView backBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_blocked_users);

        db = FirebaseFirestore.getInstance();
        currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();

        recyclerView = findViewById(R.id.blocked_users_recycler_view);
        backBtn = findViewById(R.id.back_btn);
        
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        blockedUsers = new ArrayList<>();
        adapter = new BlockedUserAdapter(this, blockedUsers, this::unblockUser);
        recyclerView.setAdapter(adapter);

        backBtn.setOnClickListener(v -> finish());

        loadBlockedUsers();
    }

    private void loadBlockedUsers() {
        db.collection("users").document(currentUserId).collection("blocked_users")
                .get()
                .addOnSuccessListener(snapshots -> {
                    blockedUsers.clear();
                    List<String> blockedIds = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots) {
                        blockedIds.add(doc.getId());
                    }

                    if (blockedIds.isEmpty()) {
                        adapter.notifyDataSetChanged();
                        return;
                    }

                    for (String id : blockedIds) {
                        db.collection("users").document(id).get().addOnSuccessListener(doc -> {
                            User user = doc.toObject(User.class);
                            if (user != null) {
                                user.setUserId(id); // Ensure ID is set
                                blockedUsers.add(user);
                                adapter.notifyDataSetChanged();
                            }
                        });
                    }
                });
    }

    private void unblockUser(User user, int position) {
        db.collection("users").document(currentUserId).collection("blocked_users").document(user.getUserId())
                .delete()
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(this, "Unblocked " + user.getName(), Toast.LENGTH_SHORT).show();
                    blockedUsers.remove(position);
                    adapter.notifyItemRemoved(position);
                });
    }
}
