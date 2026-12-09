package com.csen503.chat.store;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.csen503.chat.protocol.ChatMessage;
import com.csen503.chat.protocol.MessageType;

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

    /**
     * Record a DELIVERED / READ receipt sent by {@code recipient} for message {@code msgId}.
     * Returns the original sender's username if the status actually went up (so the caller
     * forwards the receipt), or empty if it was ignored: unknown id, not the real recipient,
     * a group message, or a status that is already equal or higher (never goes backwards).
     */
    public Optional<String> markStatus(String msgId, String recipient, MessageType receipt) {
        int level = receipt == MessageType.READ ? 2 : 1;
        if (messages.raiseStatus(msgId, recipient, level) == 0) {
            return Optional.empty();
        }
        return messages.findByMsgId(msgId).map(StoredMessage::getFromUser);
    }

    /** If msgId is a stored GROUP message, returns the group name (without the #), otherwise empty. */
    public Optional<String> groupOf(String msgId) {
        return messages.findByMsgId(msgId)
                .map(StoredMessage::getToUser)
                .filter(to -> to.startsWith("#"))
                .map(to -> to.substring(1));
    }

    /**
     * Record that {@code reader} has read the group message {@code msgId}.
     * Returns the original sender's username if this reader is NEW (so the caller forwards the READ
     * receipt), or empty if it was ignored: unknown id, not a group message, the reader is the sender
     * or not a member, or this reader was already recorded (no duplicates).
     */
    // synchronized: two members reading at the same moment must not overwrite each other's entry.
    public synchronized Optional<String> markGroupRead(String msgId, String reader, Set<String> members) {
        Optional<StoredMessage> found = messages.findByMsgId(msgId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        StoredMessage row = found.get();
        if (!row.getToUser().startsWith("#")
                || row.getFromUser().equals(reader)
                || !members.contains(reader)) {
            return Optional.empty();
        }

        Set<String> readers = new LinkedHashSet<>();
        if (row.getReadBy() != null && !row.getReadBy().isEmpty()) {
            readers.addAll(List.of(row.getReadBy().split(",")));
        }
        if (!readers.add(reader)) {
            return Optional.empty(); // this member was already counted
        }
        row.setReadBy(String.join(",", readers));
        messages.save(row);
        return Optional.of(row.getFromUser());
    }

    /**
     * One READ receipt per (member, group message) for every group message the user sent that members
     * have already read. Sent after history, so the sender's group ticks are right after a refresh,
     * a new device, or reads that happened while the sender was offline.
     */
    public List<ChatMessage> groupReceiptsFor(String username) {
        long now = System.currentTimeMillis();
        List<ChatMessage> receipts = new ArrayList<>();
        for (StoredMessage m : messages.groupReceiptsFor(username)) {
            for (String reader : m.getReadBy().split(",")) {
                if (!reader.isEmpty()) {
                    receipts.add(new ChatMessage(MessageType.READ, m.getMsgId(), 0,
                            reader, m.getFromUser(), now, ""));
                }
            }
        }
        return receipts;
    }

    /**
     * One receipt (DELIVERED or READ, matching the stored level) for every direct message the user
     * sent that was already delivered/read. Sent after history so the sender's ticks are always correct,
     * even for receipts that happened while the sender was offline.
     */
    public List<ChatMessage> receiptsFor(String username) {
        long now = System.currentTimeMillis();
        return messages.receiptsFor(username).stream()
                .map(m -> new ChatMessage(m.getStatus() >= 2 ? MessageType.READ : MessageType.DELIVERED,
                        m.getMsgId(), 0, m.getToUser(), m.getFromUser(), now, ""))
                .toList();
    }
}