package com.mohitt.camverz;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.List;

import de.hdodenhof.circleimageview.CircleImageView;

public class FriendRequestAdapter extends RecyclerView.Adapter<FriendRequestAdapter.FriendRequestViewHolder> {

    private List<FriendRequest> friendRequests;
    private Context context;

    public FriendRequestAdapter(Context context, List<FriendRequest> friendRequests) {
        this.context = context;
        this.friendRequests = friendRequests;
    }

    @NonNull
    @Override
    public FriendRequestViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_friend_request, parent, false);
        return new FriendRequestViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FriendRequestViewHolder holder, int position) {
        FriendRequest request = friendRequests.get(position);

        holder.requesterName.setText(request.getSenderName());

        int avatarResId = context.getResources().getIdentifier(request.getSenderAvatar(), "drawable", context.getPackageName());
        if (avatarResId != 0) {
            holder.requesterAvatar.setImageResource(avatarResId);
        } else {
            holder.requesterAvatar.setImageResource(R.drawable.ic_launcher_background);
        }

        holder.acceptButton.setOnClickListener(v -> acceptRequest(request, position));
        holder.rejectButton.setOnClickListener(v -> rejectRequest(request, position));
    }

    private void acceptRequest(FriendRequest request, int position) {
        String currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();

        // Add to friends list
        FirebaseFirestore.getInstance().collection("users").document(currentUserId).collection("friends").document(request.getSenderId()).set(new Friend(request.getSenderId(), request.getSenderName(), request.getSenderAvatar()));
        FirebaseFirestore.getInstance().collection("users").document(request.getSenderId()).collection("friends").document(currentUserId).set(new Friend(currentUserId, FirebaseAuth.getInstance().getCurrentUser().getDisplayName(), "")); // You might want to get the current user's avatar here

        // Remove from friend requests
        FirebaseFirestore.getInstance().collection("users").document(currentUserId).collection("friendRequests").document(request.getSenderId()).delete();

        friendRequests.remove(position);
        notifyItemRemoved(position);
        Toast.makeText(context, "Friend request accepted", Toast.LENGTH_SHORT).show();
    }

    private void rejectRequest(FriendRequest request, int position) {
        String currentUserId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        FirebaseFirestore.getInstance().collection("users").document(currentUserId).collection("friendRequests").document(request.getSenderId()).delete();

        friendRequests.remove(position);
        notifyItemRemoved(position);
        Toast.makeText(context, "Friend request rejected", Toast.LENGTH_SHORT).show();
    }

    @Override
    public int getItemCount() {
        return friendRequests.size();
    }

    class FriendRequestViewHolder extends RecyclerView.ViewHolder {
        CircleImageView requesterAvatar;
        TextView requesterName;
        Button acceptButton, rejectButton;

        public FriendRequestViewHolder(@NonNull View itemView) {
            super(itemView);
            requesterAvatar = itemView.findViewById(R.id.requester_avatar);
            requesterName = itemView.findViewById(R.id.requester_name);
            acceptButton = itemView.findViewById(R.id.accept_button);
            rejectButton = itemView.findViewById(R.id.reject_button);
        }
    }

    // You'll also need a Friend class
    public static class Friend {
        private String userId;
        private String name;
        private String avatar;

        public Friend() {}

        public Friend(String userId, String name, String avatar) {
            this.userId = userId;
            this.name = name;
            this.avatar = avatar;
        }

        public String getUserId() { return userId; }
        public void setUserId(String userId) { this.userId = userId; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getAvatar() { return avatar; }
        public void setAvatar(String avatar) { this.avatar = avatar; }
    }
}
