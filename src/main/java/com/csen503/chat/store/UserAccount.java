package com.csen503.chat.store;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One registered user = one row in the table chat_user. */
@Entity
// "user" is a reserved word in SQL, so the table gets a different name.
@Table(name = "chat_user")
public class UserAccount {

    @Id                         // primary key: usernames are unique
    private String username;
    private String passwordHash; // never the real password
    private String salt;         // random value mixed into the hash
    private long createdAt;      // registration time in ms

    // JPA needs an empty constructor to build objects from database rows.
    protected UserAccount() {}

    public UserAccount(String username, String passwordHash, String salt, long createdAt) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.salt = salt;
        this.createdAt = createdAt;
    }

    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getSalt() { return salt; }
    public long getCreatedAt() { return createdAt; }
}