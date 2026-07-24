package com.mohitt.camverz;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ChatListFragment extends Fragment {

    private RecyclerView recyclerView;
    private UserAdapter userAdapter;
    private List<User> users;
    private Set<String> userIds;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_chat_list, container, false);

        recyclerView = view.findViewById(R.id.chat_list_recycler_view);
        recyclerView.setHasFixedSize(true);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));

        userIds = new HashSet<>();
        users = new ArrayList<>();
        userAdapter = new UserAdapter(getContext(), users);
        recyclerView.setAdapter(userAdapter);

        loadChatList();

        return view;
    }

    private void loadChatList() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) return;
        String currentUserId = currentUser.getUid();

        FirebaseFirestore.getInstance().collection("chats")
                .get()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        userIds.clear();
                        for (DocumentSnapshot document : task.getResult()) {
                            Message message = document.toObject(Message.class);
                            if (message.getSenderId().equals(currentUserId)) {
                                userIds.add(message.getReceiverId());
                            } else if (message.getReceiverId().equals(currentUserId)) {
                                userIds.add(message.getSenderId());
                            }
                        }
                        loadUsers();
                    }
                });
    }

    private void loadUsers() {
        FirebaseFirestore.getInstance().collection("users")
                .get()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        users.clear();
                        for (DocumentSnapshot document : task.getResult()) {
                            User user = document.toObject(User.class);
                            if (userIds.contains(user.getUid())) {
                                users.add(user);
                            }
                        }
                        userAdapter.notifyDataSetChanged();
                    }
                });
    }
}
