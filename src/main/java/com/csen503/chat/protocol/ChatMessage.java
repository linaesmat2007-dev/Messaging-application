package com.csen503.chat.protocol;

import java.util.UUID;

/**
 * The ONE message object used everywhere inside the server.
 *
 * Both application-layer protocols (JSON and the custom CHT/1 text protocol) are just two
 * different ways of turning this object into a String and back. That conversion is called
 * encapsulation (encode) and de-encapsulation (decode), done by a ProtocolCodec.
 *
 * Fields:
 *  type - what kind of message this is (see MessageType)
 *  id   - unique id chosen by the SENDER. The server uses it to detect duplicates
 *         (if a phone re-sends the same message after reconnecting, it is stored only once).
 *  seq  - sequence number given by the SERVER when a MSG is stored (1, 2, 3, ...).
 *         A client remembers the highest seq it has; after being offline it asks for "everything after seq".
 *  from - username of the sender. For MSG the server overwrites it, so nobody can pretend to be someone else.
 *  to   - username of the receiver, or "#groupName" for a group.
 *  ts   - time the sender created the message, in milliseconds since 1970 (used for latency).
 *  body - the text. For LOGIN / REGISTER it carries the password.
 *
 * Text fields are never null: missing values are stored as "" so both codecs can always write them.
 */
public class ChatMessage {

    private MessageType type;
    private String id = "";
    private long seq;
    private String from = "";
    private String to = "";
    private long ts;
    private String body = "";

    /** Empty constructor: needed by JSON libraries (Jackson) to build the object field by field. */
    public ChatMessage() {
    }

    public ChatMessage(MessageType type, String id, long seq, String from, String to, long ts, String body) {
        this.type = type;
        setId(id);
        this.seq = seq;
        setFrom(from);
        setTo(to);
        this.ts = ts;
        setBody(body);
    }

    /** A message created by the server itself (from = "server", new random id, current time). */
    public static ChatMessage fromServer(MessageType type, String to, String body) {
        return new ChatMessage(type, UUID.randomUUID().toString(), 0, "server", to, System.currentTimeMillis(), body);
    }

    /** Shortcut for an ERROR message with a human-readable reason. */
    public static ChatMessage error(String reason) {
        return fromServer(MessageType.ERROR, "", reason);
    }

    private static String clean(String s) {
        return s == null ? "" : s;
    }

    public MessageType getType() { return type; }
    public void setType(MessageType type) { this.type = type; }

    public String getId() { return id; }
    public void setId(String id) { this.id = clean(id); }

    public long getSeq() { return seq; }
    public void setSeq(long seq) { this.seq = seq; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = clean(from); }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = clean(to); }

    public long getTs() { return ts; }
    public void setTs(long ts) { this.ts = ts; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = clean(body); }

    @Override
    public String toString() {
        return type + "{id=" + id + ", seq=" + seq + ", from=" + from + ", to=" + to + ", ts=" + ts
                + ", body=" + (body.length() > 30 ? body.substring(0, 30) + "..." : body) + "}";
    }
}