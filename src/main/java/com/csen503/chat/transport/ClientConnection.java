package com.csen503.chat.transport;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import com.csen503.chat.metrics.MetricsService;
import com.csen503.chat.protocol.ChatMessage;
import com.csen503.chat.protocol.ProtocolCodec;

/**
 * One connected phone (one open WebSocket = one TCP connection).
 *
 * Remembers:
 *  - the socket session
 *  - which protocol (codec) this phone chose: json or text
 *  - the username, once the phone has logged in
 *
 * Why the "Concurrent...Decorator"? Several threads can try to send to the same phone at the same
 * time (e.g. two friends message you at once). A plain WebSocketSession does not allow two sends at
 * the same time. The decorator queues them safely (up to 512 KB, max 5 s per send).
 */
public class ClientConnection {

    private static final Logger log = LoggerFactory.getLogger(ClientConnection.class);

    private final WebSocketSession session;
    private final ProtocolCodec codec;
    private final MetricsService metrics;
    private volatile String username; // null until LOGIN / REGISTER succeeds
        private volatile long lastSeen = System.currentTimeMillis(); // last time this phone sent us anything

    public ClientConnection(WebSocketSession rawSession, ProtocolCodec codec, MetricsService metrics) {
        this.session = new ConcurrentWebSocketSessionDecorator(rawSession, 5000, 512 * 1024);
        this.codec = codec;
        this.metrics = metrics;
    }

    /**
     * Encode the message with this phone's protocol and send it.
     * Never throws: if this one phone is broken, we log it and return false,
     * so one bad connection can never crash the loop that sends to everyone else.
     */
    public boolean send(ChatMessage message) {
        if (!session.isOpen()) {
            return false;
        }
        try {
            String raw = codec.encode(message);
            session.sendMessage(new TextMessage(raw));
            metrics.recordOut(raw.getBytes(StandardCharsets.UTF_8).length);
            return true;
        } catch (Exception e) {
            metrics.recordSendFailure();
            log.warn("Send to {} ({}) failed: {}", username, getId(), e.getMessage());
            return false;
        }
    }

    /** Close this connection only (used after a transport error). */
    public void closeQuietly(CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
            // already closed - nothing to do
        }
    }

    public String getId() {
        return session.getId();
    }

    public String getRemoteAddress() {
        return session.getRemoteAddress() == null ? "?" : session.getRemoteAddress().toString();
    }

    public ProtocolCodec getCodec() {
        return codec;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }
        /** Called for every frame received: proves the phone is still there. */
    public void touch() {
        lastSeen = System.currentTimeMillis();
    }

    public long getLastSeen() {
        return lastSeen;
    }

    public boolean isAuthenticated() {
        return username != null;
    }
}