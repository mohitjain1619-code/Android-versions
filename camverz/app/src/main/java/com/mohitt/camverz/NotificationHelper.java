package com.mohitt.camverz;

import com.google.firebase.firestore.FirebaseFirestore;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class NotificationHelper {

    private static final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /**
     * Create a notification for a specific user
     */
    public static void createNotification(String userId, String type, String title, String message, String relatedId) {
        Map<String, Object> notification = new HashMap<>();
        notification.put("type", type); // "message", "follow", "like", etc.
        notification.put("title", title);
        notification.put("message", message);
        notification.put("relatedId", relatedId); // postId, userId, etc.
        notification.put("timestamp", new Date().getTime());
        notification.put("read", false);

        // Store under notifications/{userId}/userNotifications/{notificationId}
        db.collection("notifications").document(userId).collection("userNotifications")
                .document() // Auto-generate notificationId
                .set(notification)
                .addOnSuccessListener(aVoid -> {
                    // Notification created successfully
                })
                .addOnFailureListener(e -> {
                    // Handle error
                });
    }

    /**
     * Delete a notification
     */
    public static void deleteNotification(String userId, String notificationId) {
        db.collection("notifications").document(userId).collection("userNotifications")
                .document(notificationId)
                .delete()
                .addOnSuccessListener(aVoid -> {
                    // Notification deleted successfully
                })
                .addOnFailureListener(e -> {
                    // Handle error
                });
    }

    /**
     * Mark notification as read
     */
    public static void markAsRead(String userId, String notificationId) {
        db.collection("notifications").document(userId).collection("userNotifications")
                .document(notificationId)
                .update("read", true)
                .addOnSuccessListener(aVoid -> {
                    // Notification marked as read
                })
                .addOnFailureListener(e -> {
                    // Handle error
                });
    }

    /**
     * Get all notifications for a user
     */
    public static void getNotifications(String userId, NotificationCallback callback) {
        db.collection("notifications").document(userId).collection("userNotifications")
                .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .addSnapshotListener((value, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    if (value != null) {
                        callback.onSuccess(value.getDocuments());
                    }
                });
    }

    public interface NotificationCallback {
        void onSuccess(java.util.List<com.google.firebase.firestore.DocumentSnapshot> notifications);
        void onError(String error);
    }
}
