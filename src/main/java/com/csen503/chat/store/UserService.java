package com.csen503.chat.store;

import java.util.List;

import org.springframework.stereotype.Service;

/**
 * PLACEHOLDER created by Member 1 so the project compiles from day one.
 * OWNER: Member 3 — user registration + database (additional feature).
 * Keep these method names and parameters, because ChatSocketHandler calls them.
 * For now it accepts everyone, so the rest of the team can test.
 */
@Service
public class UserService {

    /** Create an account. Returns false if the username is already taken. */
    public boolean register(String username, String password) {
        return true; // TODO Member 3
    }

    /** Check username + password. */
    public boolean login(String username, String password) {
        return true; // TODO Member 3
    }

    /** All registered usernames (used for the contact list). */
    public List<String> allUsers() {
        return List.of(); // TODO Member 3
    }
}