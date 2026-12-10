package com.csen503.chat.store;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Registration and login backed by the database (table chat_user).
 * Passwords are never stored: only a random salt and SHA-256(salt + password).
 * ChatSocketHandler calls these methods when a phone sends REGISTER or LOGIN.
 */
@Service
public class UserService {

    private final UserRepository users;

    // Spring sees this constructor and automatically passes in the repository.
    public UserService(UserRepository users) {
        this.users = users;
    }

    /** Create an account. Returns false if the username is taken or the username/password is empty. */
    public boolean register(String username, String password) {
        // Rule: username and password must not be empty
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return false;
        }

        // Rule: usernames are unique
        if (users.existsById(username)) {
            return false;
        }

        // Fresh random salt per user, then hash = SHA-256(salt + password)
        String salt = PasswordHasher.newSalt();
        String passwordHash = PasswordHasher.hash(salt, password);

        UserAccount account = new UserAccount(
                username,
                passwordHash,
                salt,
                System.currentTimeMillis()
        );

        try {
            // saveAndFlush writes to the database immediately, so a clash is detected here
            users.saveAndFlush(account);
            return true;
        } catch (DataIntegrityViolationException e) {
            // Another registration may have taken this username at the same moment
            // (the username is the primary key, so the database refuses the second one).
            return false;
        }
    }

    /** Check username + password. Returns false for an unknown user or a wrong password. */
    public boolean login(String username, String password) {
        if (username == null || password == null || password.isEmpty()) {
            return false;
        }

        // Unknown user -> empty -> false.
        // Known user -> hash the typed password with the stored salt and compare with the stored hash.
        return users.findById(username)
                .map(account -> PasswordHasher.matches(
                        account.getSalt(),
                        password,
                        account.getPasswordHash()
                ))
                .orElse(false);
    }

    /** All registered usernames, sorted A-Z (used for the contact list and the online/offline dots). */
    public List<String> allUsers() {
        return users.findAll().stream()
                .map(UserAccount::getUsername)
                .sorted()
                .toList();
    }
}