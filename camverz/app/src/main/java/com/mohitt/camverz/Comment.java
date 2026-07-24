package com.mohitt.camverz;

import java.util.List;

public class Comment {
    private String commentId;
    private String text;
    private String userId;
    private long timestamp;
    private List<String> likes;
    private String parentId; // ID of the comment this is a reply to

    public Comment() {
        // Default constructor required for calls to DataSnapshot.getValue(Comment.class)
    }

    // Getters and setters for all fields
    public String getCommentId() {
        return commentId;
    }

    public void setCommentId(String commentId) {
        this.commentId = commentId;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public List<String> getLikes() {
        return likes;
    }

    public void setLikes(List<String> likes) {
        this.likes = likes;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }
}
