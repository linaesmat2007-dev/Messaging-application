package com.csen503.chat.group;

import org.springframework.stereotype.Service;
import java.util.*;
import java.util.stream.Collectors;

/** Group logic. Method names are fixed by Lina's code: do not rename them. */
@Service
public class GroupService {
    private final GroupRepository repo;

    public GroupService(GroupRepository repo) { this.repo = repo; }

    /** Creates a group. Returns its members, or null if the name is invalid or already taken. */
    public Set<String> create(String name, String creator, Set<String> members) {
        if (name == null || !name.matches("[A-Za-z0-9_]{1,20}")) return null;  // 1-20 letters/digits/_
        if (repo.existsById(name)) return null;                                // name already used
        Set<String> all = new HashSet<>(members);
        all.add(creator);                                                      // creator is always a member
        repo.save(new ChatGroup(name, creator, all));
        return all;
    }

    /** Members of a group, or an empty set if it doesn't exist. */
    public Set<String> membersOf(String name) {
        return repo.findById(name).map(g -> (Set<String>) new HashSet<>(g.getMembers())).orElse(Set.of());
    }

    public boolean isMember(String name, String user) {
        return repo.findById(name).map(g -> g.getMembers().contains(user)).orElse(false);
    }

    /** Names (without '#') of all groups the user belongs to. */
    public Set<String> groupsOf(String user) {
        return repo.findByMembersContaining(user).stream()
                .map(ChatGroup::getName).collect(Collectors.toSet());
    }
}
