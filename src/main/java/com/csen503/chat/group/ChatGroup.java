package com.csen503.chat.group;

import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;

/** One group chat, stored in table chat_group ("group" is a reserved SQL word). */
@Entity
@Table(name = "chat_group")
public class ChatGroup {
    @Id
    private String name;                       // without the '#'

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "chat_group_members")
    private Set<String> members = new HashSet<>();

    private String createdBy;
    private long createdAt;

    protected ChatGroup() {}                   // required by JPA

    public ChatGroup(String name, String createdBy, Set<String> members) {
        this.name = name;
        this.createdBy = createdBy;
        this.members = new HashSet<>(members);
        this.createdAt = System.currentTimeMillis();
    }

    public String getName() { return name; }
    public Set<String> getMembers() { return members; }
    public String getCreatedBy() { return createdBy; }
    public long getCreatedAt() { return createdAt; }
}
