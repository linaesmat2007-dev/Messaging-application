package com.csen503.chat.group;

import java.util.Set;

import org.springframework.stereotype.Service;

/**
 * PLACEHOLDER created by Member 1 so the project compiles from day one.
 * OWNER: Member 2 — group chat (additional feature). Keep these method names and parameters,
 * because ChatSocketHandler and MessageRouter call them. Group names are passed WITHOUT the "#".
 */
@Service
public class GroupService {

    /** Create a group. Returns the final member set, or null if the name is taken / invalid. */
    public Set<String> create(String name, String creator, Set<String> members) {
        return null; // TODO Member 2
    }

    /** All usernames in the group (empty set if the group does not exist). */
    public Set<String> membersOf(String name) {
        return Set.of(); // TODO Member 2
    }

    /** True if user is a member of the group. */
    public boolean isMember(String name, String user) {
        return false; // TODO Member 2
    }

    /** Names of all groups the user belongs to. */
    public Set<String> groupsOf(String user) {
        return Set.of(); // TODO Member 2
    }
}