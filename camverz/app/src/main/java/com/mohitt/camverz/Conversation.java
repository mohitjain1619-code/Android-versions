package com.mohitt.camverz;

public class Conversation {
    private String name;
    private String lastMessage;
    private String profileImageUrl;

    public Conversation(String name, String lastMessage, String profileImageUrl) {
        this.name = name;
        this.lastMessage = lastMessage;
        this.profileImageUrl = profileImageUrl;
    }

    public String getName() {
        return name;
    }

    public String getLastMessage() {
        return lastMessage;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }
}
