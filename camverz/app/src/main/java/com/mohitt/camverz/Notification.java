package com.mohitt.camverz;

public class Notification {
    private String userId;
    private String userName;
    private String userAvatar;
    private String message;
    private long timestamp;
    private String type; // e.g., "like", "comment", "friend_request"

    public Notification() {
        // Default constructor
    }

    public Notification(String userId, String userName, String userAvatar, String message, long timestamp, String type) {
        this.userId = userId;
        this.userName = userName;
        this.userAvatar = userAvatar;
        this.message = message;
        this.timestamp = timestamp;
        this.type = type;
    }

    // Getters and Setters
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getUserAvatar() { return userAvatar; }
    public void setUserAvatar(String userAvatar) { this.userAvatar = userAvatar; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
}
