package com.csen503.chat.store;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<StoredMessage, Long> {

    // Spring builds this query from the method name: "find by msgId".
    // Used for duplicate detection.
    Optional<StoredMessage> findByMsgId(String msgId);

    // Everything newer than seq `after` that this user sent, received,
    // or that was sent to one of their groups, oldest first.
    // Used for offline sync.
    @Query("select m from StoredMessage m where m.seq > :after and "
         + "(m.fromUser = :user or m.toUser = :user or m.toUser in :groupTargets) "
         + "order by m.seq")
    List<StoredMessage> history(@Param("after") long after,
                                @Param("user") String user,
                                @Param("groupTargets") Collection<String> groupTargets);
}