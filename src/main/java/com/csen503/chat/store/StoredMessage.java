package com.csen503.chat.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import com.csen503.chat.protocol.ChatMessage;
import com.csen503.chat.protocol.MessageType;

/** One stored chat message = one row in chat_message. */
@Entity
@Table(name = "chat_message")
public class StoredMessage {

    // The database hands out 1, 2, 3... automatically. This number IS our seq.
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long seq;

    // The sender's unique id. The unique constraint is the last line of
    // defence against duplicates: the database refuses a second copy.
    @Column(unique = true, nullable = false)
    private String msgId;

    // Named fromUser/toUser because "from" and "to" are reserved SQL words.
    private String fromUser;
    private String toUser;   // a username, or #groupName

    private long ts;         // sender's time (ms)
    private long serverTime; // when the server stored it (ms)

    @Column(length = 4000)
    private String body;

    // Receipt level: 0 = pending, 1 = delivered (one tick), 2 = read (two ticks).
    // Only ever increases. Nullable so rows created before this column existed still load (null = 0).
    private Integer status = 0;

    // Group messages only: usernames of the members who have read it, separated by commas.
    // Nullable, so old rows still load (null = nobody has read it yet).
    @Column(length = 2000)
    private String readBy;

    protected StoredMessage() {}

    public StoredMessage(String msgId, String fromUser, String toUser,
                         long ts, long serverTime, String body) {
        this.msgId = msgId;
        this.fromUser = fromUser;
        this.toUser = toUser;
        this.ts = ts;
        this.serverTime = serverTime;
        this.body = body;
    }

    public Long getSeq() { return seq; }
    public String getMsgId() { return msgId; }
    public String getFromUser() { return fromUser; }
    public String getToUser() { return toUser; }
    public long getTs() { return ts; }
    public long getServerTime() { return serverTime; }
    public String getBody() { return body; }
    public int getStatus() { return status == null ? 0 : status; }
    public String getReadBy() { return readBy; }
    public void setReadBy(String readBy) { this.readBy = readBy; }

        /** Turns this database row back into the shared ChatMessage object (type MSG). */
    public ChatMessage toChatMessage() {
        return new ChatMessage(MessageType.MSG, msgId, seq == null ? 0 : seq,
                fromUser, toUser, ts, body);
    }
    
}