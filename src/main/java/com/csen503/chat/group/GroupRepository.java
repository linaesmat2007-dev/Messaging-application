package com.csen503.chat.group;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface GroupRepository extends JpaRepository<ChatGroup, String> {
    // all groups that contain this user as a member
    List<ChatGroup> findByMembersContaining(String user);
}
