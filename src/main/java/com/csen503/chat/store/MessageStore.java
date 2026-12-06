package com.csen503.chat.store;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Service;

import com.csen503.chat.protocol.ChatMessage;

/**
 * PLACEHOLDER created by Member 1 so the project compiles from day one.
 * OWNER: Member 3 — persistent message storage, sequence numbers, duplicate detection, offline sync.
 * Keep these method names and parameters, because ChatSocketHandler calls them.
 */
@Service
public class MessageStore {

    /** Result of save(): the stored message (with its seq) and whether it was already stored before. */
    public record SaveResult(ChatMessage message, boolean duplicate) {
    }

    private final AtomicLong nextSeq = new AtomicLong(); // TODO Member 3: the database gives the seq

    /**
     * Store a MSG. If a message with the same id was already stored, do NOT store it again:
     * return the old one with duplicate = true.
     */
    public SaveResult save(ChatMessage message) {
        message.setSeq(nextSeq.incrementAndGet()); // TODO Member 3: save to DB + detect duplicates
        return new SaveResult(message, false);
    }

    /**
     * Every MSG with seq > afterSeq that the user should see: sent by them, sent to them,
     * or sent to "#g" for any group g in groups. Ordered by seq (oldest first).
     */
    public List<ChatMessage> historyFor(String username, long afterSeq, Set<String> groups) {
        return List.of(); // TODO Member 3
    }
}