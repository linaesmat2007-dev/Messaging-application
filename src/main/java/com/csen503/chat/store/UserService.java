
package com.csen503.chat.store;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    /** Create an account. Returns false if the username is already taken. */
    public boolean register(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            return false;
        }

        if (users.existsById(username)) {
            return false;
        }

        String salt = PasswordHasher.newSalt();
        String passwordHash = PasswordHasher.hash(salt, password);

        UserAccount account = new UserAccount(
                username,
                passwordHash,
                salt,
                System.currentTimeMillis()
        );

        try {
            users.saveAndFlush(account);
            return true;
        } catch (DataIntegrityViolationException e) {
            // Another registration may have taken this username simultaneously.
            return false;
        }
    }

    /** Check username + password. */
    public boolean login(String username, String password) {
        if (username == null || password == null || password.isEmpty()) {
            return false;
        }

        return users.findById(username)
                .map(account -> PasswordHasher.matches(
                        account.getSalt(),
                        password,
                        account.getPasswordHash()
                ))
                .orElse(false);
    }

    /** All registered usernames (used for the contact list). */
    public List<String> allUsers() {
        return users.findAll().stream()
                .map(UserAccount::getUsername)
                .sorted()
                .toList();
    }
}
