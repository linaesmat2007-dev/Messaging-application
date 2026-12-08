package com.csen503.chat.store;

import java.util.List;

import org.springframework.stereotype.Service;

/**
 * Registration and login backed by the database (table chat_user).
 * Passwords are never stored: only a random salt and SHA-256(salt + password).
 */
@Service
public class UserService {

    private final UserRepository users;

    // Spring sees this constructor and automatically passes in the repository.
    public UserService(UserRepository users) {
        this.users = users;
    }

    /** Create an account. Returns false if the username is already taken or the password is empty. */
    // synchronized: two people registering the same name at the same moment can't both succeed.
    public synchronized boolean register(String username, String password) {
        if (username == null || username.isEmpty()) return false;
        if (password == null || password.isEmpty()) return false; // rule: empty password is rejected
        if (users.existsById(username)) return false;             // rule: username must be unique

        String salt = PasswordHasher.newSalt();                   // fresh random salt per user
        String hash = PasswordHasher.hash(salt, password);
        users.save(new UserAccount(username, hash, salt, System.currentTimeMillis()));
        return true;
    }

    /** Check username + password. */
    public boolean login(String username, String password) {
        if (username == null || password == null) return false;
        return users.findById(username)                           // unknown user -> empty -> false
                .map(u -> PasswordHasher.matches(u.getSalt(), password, u.getPasswordHash()))
                .orElse(false);
    }

    /** All registered usernames, sorted (used for the contact list). */
    public List<String> allUsers() {
        return users.findAll().stream()
                .map(UserAccount::getUsername)
                .sorted()
                .toList();
    }
}