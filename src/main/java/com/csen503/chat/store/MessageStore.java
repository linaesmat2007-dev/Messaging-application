package com.csen503.chat.store;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.csen503.chat.protocol.ChatMessage;

/**
 * Persistent message storage: sequence numbers, duplicate detection, history for offline sync.
 */
@Service
public class MessageStore {

    /** Result of save(): the stored message (with its seq) and whether it was already stored before. */
    public record SaveResult(ChatMessage message, boolean duplicate) {
    }

    private final MessageRepository messages;

    public MessageStore(MessageRepository messages) {
        this.messages = messages;
    }

    /**
     * Store a MSG. If a message with the same id was already stored, do NOT store it again:
     * return the old one with duplicate = true.
     */
    // synchronized: if two copies of the same id arrive at the same moment, the second one
    // waits, then finds the first one already stored. So both can never be saved.
    public synchronized SaveResult save(ChatMessage m) {
        // 1) Duplicate check: has this id been stored before?
        Optional<StoredMessage> existing = messages.findByMsgId(m.getId());
        if (existing.isPresent()) {
            return new SaveResult(existing.get().toChatMessage(), true);
        }

        // 2) New message: save it. The database creates the seq (1, 2, 3...) by itself.
        StoredMessage row = new StoredMessage(
                m.getId(), m.getFrom(), m.getTo(), m.getTs(),
                System.currentTimeMillis(), m.getBody());
        row = messages.save(row);

        // 3) Put the generated seq into the message so the server can send ACK(id, seq).
        m.setSeq(row.getSeq());
        return new SaveResult(m, false);
    }

    /**
     * Every MSG with seq > afterSeq that the user should see: sent by them, sent to them,
     * or sent to "#g" for any group g in groups. Ordered by seq (oldest first).
     */
    public List<ChatMessage> historyFor(String username, long afterSeq, Set<String> groups) {
        // The database stores group targets WITH the '#', e.g. "#friends".
        List<String> groupTargets = new ArrayList<>();
        for (String g : groups) {
            groupTargets.add("#" + g);
        }
        // An empty "in ()" list fails on some databases, so use a dummy that matches nothing.
        if (groupTargets.isEmpty()) {
            groupTargets.add("#__none__");
        }

        return messages.history(afterSeq, username, groupTargets).stream()
                .map(StoredMessage::toChatMessage)
                .toList();
    }
}