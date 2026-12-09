package com.csen503.chat.store;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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

    // Atomic "raise status": a single UPDATE that only succeeds if the new level is higher and the
    // caller is the real recipient. Returns the number of rows changed (0 = ignored, 1 = raised).
    // Because the check and the write are one statement, two receipts racing can never lower a status.
    @Modifying
    @Transactional
    @Query("update StoredMessage m set m.status = :status "
         + "where m.msgId = :id and m.toUser = :recipient "
         + "and (m.status is null or m.status < :status)")
    int raiseStatus(@Param("id") String msgId,
                    @Param("recipient") String recipient,
                    @Param("status") int status);

    // Direct messages this user SENT that already have a receipt (status > 0).
    // Used to restore ticks after the sender was offline or logged in on a new device.
    @Query("select m from StoredMessage m where m.fromUser = :user and m.status > 0 "
         + "and m.toUser not like '#%' order by m.seq")
    List<StoredMessage> receiptsFor(@Param("user") String user);

    // Group messages this user SENT that at least one member has already read.
    // Used to restore the group read ticks after the sender was offline or logged in on a new device.
    @Query("select m from StoredMessage m where m.fromUser = :user and m.toUser like '#%' "
         + "and m.readBy is not null order by m.seq")
    List<StoredMessage> groupReceiptsFor(@Param("user") String user);
}