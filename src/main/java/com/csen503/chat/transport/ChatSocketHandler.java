package com.csen503.chat.transport;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.csen503.chat.group.GroupService;
import com.csen503.chat.metrics.MetricsService;
import com.csen503.chat.protocol.ChatMessage;
import com.csen503.chat.protocol.MessageType;
import com.csen503.chat.protocol.ProtocolCodec;
import com.csen503.chat.protocol.ProtocolException;
import com.csen503.chat.store.MessageStore;
import com.csen503.chat.store.UserService;
import java.util.concurrent.CompletableFuture;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * THE CORE OF THE TRANSPORT LAYER. Spring calls these four methods for every phone:
 *
 *  afterConnectionEstablished  a phone opened a WebSocket (TCP connection is up)
 *  handleTextMessage           a phone sent us text -> decode -> do what it asks
 *  handleTransportError        the network broke for ONE phone
 *  afterConnectionClosed       ONE phone's socket closed (tab closed, Wi-Fi lost, airplane mode...)
 *
 * Each phone is served on its own thread, so many phones work at the same time.
 * Every step is wrapped in try/catch, so a problem with one phone never affects the others.
 *
 * Reliability (no loss, no duplicates) works like this:
 *  1. The phone gives every message a unique id and keeps it in an "outbox".
 *  2. We store it (MessageStore gives it a seq) and reply ACK(id, seq).
 *  3. The phone removes it from the outbox only after the ACK. No ACK (e.g. Wi-Fi dropped)?
 *     It re-sends after reconnecting.
 *  4. If we receive an id we already stored, MessageStore says "duplicate": we ACK again
 *     but do NOT store or deliver it again.
 *  5. On login the phone sends the last seq it has; we send everything newer (offline sync).
 */
@Component
public class ChatSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatSocketHandler.class);

    /** Usernames: 1-20 letters, digits or _ (keeps them safe inside both protocols, and "#" is reserved for groups). */
    private static final Pattern NAME_RULE = Pattern.compile("[A-Za-z0-9_]{1,20}");
        /** Phones PING every 4 s; a connection silent for longer than this is treated as dead. */
    private static final long IDLE_TIMEOUT_MS = 9000;

    private final Map<String, ProtocolCodec> codecsByName;
    private final SessionRegistry registry;
    private final MessageRouter router;
    private final MetricsService metrics;
    private final UserService userService;
    private final MessageStore messageStore;
    private final GroupService groupService;

    public ChatSocketHandler(List<ProtocolCodec> codecs, SessionRegistry registry, MessageRouter router,
                             MetricsService metrics, UserService userService, MessageStore messageStore,
                             GroupService groupService) {
        // Spring gives us every ProtocolCodec bean (JsonCodec, TextCodec); index them by name
        this.codecsByName = codecs.stream().collect(Collectors.toMap(ProtocolCodec::name, Function.identity()));
        this.registry = registry;
        this.router = router;
        this.metrics = metrics;
        this.userService = userService;
        this.messageStore = messageStore;
        this.groupService = groupService;
    }

    // ------------------------------------------------------------------ connection opened

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        // URL is /ws/json or /ws/text -> the last part selects the protocol
        String path = session.getUri() == null ? "" : session.getUri().getPath();
        String protocolName = path.substring(path.lastIndexOf('/') + 1);
        ProtocolCodec codec = codecsByName.get(protocolName);
        if (codec == null) {
            session.close(CloseStatus.NOT_ACCEPTABLE.withReason("unknown protocol " + protocolName));
            return;
        }
        ClientConnection connection = new ClientConnection(session, codec, metrics);
        registry.add(connection);
        metrics.recordConnect();
        log.info("CONNECT    {} from {} using {} (active: {})",
                connection.getId(), connection.getRemoteAddress(), codec.name(), registry.size());
    }

    // ------------------------------------------------------------------ message received

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage text) {
        ClientConnection connection = registry.get(session.getId());
        if (connection == null) {
            return;
        }
        connection.touch(); // any frame (even a PING) proves the phone is alive
        String raw = text.getPayload();
        metrics.recordIn(connection.getCodec().name(), raw.getBytes(StandardCharsets.UTF_8).length);

        // 1) de-encapsulate: text -> ChatMessage (the codec checks the protocol rules)
        ChatMessage message;
        try {
            message = connection.getCodec().decode(raw);
        } catch (ProtocolException | RuntimeException e) {
            metrics.recordDecodeError();
            log.warn("BAD FRAME  from {}: {}", connection.getId(), e.getMessage());
            connection.send(ChatMessage.error("bad message: " + e.getMessage()));
            return;
        }

        // 2) do what the message asks; any bug here only affects this one message
        try {
            dispatch(connection, message);
        } catch (RuntimeException e) {
            log.error("Error handling {} from {}", message, connection.getUsername(), e);
            connection.send(ChatMessage.error("server error while handling " + message.getType()));
        }
    }

    private void dispatch(ClientConnection connection, ChatMessage message) {
        if (message.getType() == null) {
            connection.send(ChatMessage.error("missing type"));
            return;
        }
        switch (message.getType()) {
            case REGISTER -> handleAuth(connection, message, true);
            case LOGIN -> handleAuth(connection, message, false);
            case PING -> connection.send(new ChatMessage(MessageType.PONG, message.getId(), 0, "server",
                    message.getFrom(), message.getTs(), "")); // same id + ts so the phone can compute round-trip time
            default -> {
                if (!connection.isAuthenticated()) {
                    connection.send(ChatMessage.error("please log in first"));
                    return;
                }
                switch (message.getType()) {
                    case MSG -> handleChat(connection, message);
                    case SYNC -> sendHistory(connection, message.getSeq());
                    case DELIVERED, READ -> handleReceipt(connection, message);
                    case GROUP_CREATE -> handleGroupCreate(connection, message);
                    default -> connection.send(ChatMessage.error("clients cannot send " + message.getType()));
                }
            }
        }
    }

    // ------------------------------------------------------------------ REGISTER / LOGIN

    private void handleAuth(ClientConnection connection, ChatMessage message, boolean isRegister) {
        String username = message.getFrom();
        if (!NAME_RULE.matcher(username).matches()) {
            connection.send(ChatMessage.fromServer(MessageType.AUTH_FAIL, username,
                    "username must be 1-20 letters, digits or _"));
            return;
        }
        boolean ok = isRegister
                ? userService.register(username, message.getBody())
                : userService.login(username, message.getBody());
        if (!ok) {
            connection.send(ChatMessage.fromServer(MessageType.AUTH_FAIL, username,
                    isRegister ? "username already taken" : "wrong username or password"));
            return;
        }

        // bind FIRST, then read history: a message arriving in between is pushed live,
        // so nothing can fall in a gap (the phone removes any double copy by id).
        registry.bind(username, connection);
        log.info("LOGIN      {} as {}", connection.getId(), username);
        connection.send(ChatMessage.fromServer(MessageType.AUTH_OK, username, "welcome " + username));
        for (String group : groupService.groupsOf(username)) {
            connection.send(groupInfo(group, groupService.membersOf(group)));
        }
        sendHistory(connection, message.getSeq()); // offline sync: everything after the client's last seq
        broadcastPresence();
    }

    // ------------------------------------------------------------------ chat messages

    private void handleChat(ClientConnection connection, ChatMessage message) {
        String sender = connection.getUsername();
        message.setFrom(sender); // never trust the "from" written by the phone
        if (message.getId().isBlank() || message.getTo().isBlank()) {
            connection.send(ChatMessage.error("MSG needs an id and a receiver"));
            return;
        }
        String to = message.getTo();
        if (to.startsWith("#") && !groupService.isMember(to.substring(1), sender)) {
            connection.send(ChatMessage.error("you are not in group " + to));
            return;
        }

        MessageStore.SaveResult result = messageStore.save(message);
        ChatMessage stored = result.message();

        // ACK in both cases, so the phone stops re-sending
        connection.send(new ChatMessage(MessageType.ACK, stored.getId(), stored.getSeq(), "server",
                sender, stored.getTs(), ""));

        if (result.duplicate()) {
            log.info("DUPLICATE  {} from {} ignored", stored.getId(), sender);
            return; // already delivered once -> do not deliver again (no duplication)
        }
        router.deliver(stored, connection);
    }

    /**
     * Delivery / read receipt: stored once, forwarded to the original sender only if the status rose.
     * Direct chats keep a status level; group messages keep the list of members who read them.
     * The status lives in the database, so ticks survive logouts, restarts and new devices.
     */
    private void handleReceipt(ClientConnection connection, ChatMessage receipt) {
        String recipient = connection.getUsername();
        if (receipt.getId().isBlank() || receipt.getTo().startsWith("#")) {
            return;
        }

        // Group message: only READ is tracked. Remember who read it (in the database) and forward
        // the receipt to the original sender, who shows two ticks once ALL members have read it.
        Optional<String> group = messageStore.groupOf(receipt.getId());
        if (group.isPresent()) {
            if (receipt.getType() == MessageType.READ) {
                messageStore.markGroupRead(receipt.getId(), recipient, groupService.membersOf(group.get()))
                        .ifPresent(sender -> router.sendToUser(sender, new ChatMessage(MessageType.READ,
                                receipt.getId(), 0, recipient, sender, receipt.getTs(), "")));
            }
            return;
        }

        // Direct message: stored once, forwarded only if the status rose.
        messageStore.markStatus(receipt.getId(), recipient, receipt.getType()).ifPresent(sender ->
                router.sendToUser(sender, new ChatMessage(receipt.getType(), receipt.getId(), 0,
                        recipient, sender, receipt.getTs(), "")));
    }

    /** Offline sync: send every stored message newer than afterSeq, then the sender's receipts (direct + group), then HISTORY_END. */
    private void sendHistory(ClientConnection connection, long afterSeq) {
        String user = connection.getUsername();
        List<ChatMessage> history = messageStore.historyFor(user, afterSeq, groupService.groupsOf(user));
        for (ChatMessage old : history) {
            connection.send(old);
        }
        for (ChatMessage receipt : messageStore.receiptsFor(user)) {
            connection.send(receipt); // restores one/two ticks on messages this user sent
        }
        for (ChatMessage receipt : messageStore.groupReceiptsFor(user)) {
            connection.send(receipt); // restores the group read ticks (the page counts the readers)
        }
        connection.send(ChatMessage.fromServer(MessageType.HISTORY_END, user, String.valueOf(history.size())));
    }

    // ------------------------------------------------------------------ groups (logic is Member 2's GroupService)

    private void handleGroupCreate(ClientConnection connection, ChatMessage message) {
        String name = message.getTo().startsWith("#") ? message.getTo().substring(1) : message.getTo();
        if (!NAME_RULE.matcher(name).matches()) {
            connection.send(ChatMessage.error("group name must be 1-20 letters, digits or _"));
            return;
        }
        Set<String> members = Arrays.stream(message.getBody().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(TreeSet::new));
        members.add(connection.getUsername());

        Set<String> created = groupService.create(name, connection.getUsername(), members);
        if (created == null) {
            connection.send(ChatMessage.error("could not create group #" + name + " (name taken?)"));
            return;
        }
        ChatMessage info = groupInfo(name, created);
        for (String member : created) {
            router.sendToUser(member, info); // offline members get it at their next login
        }
    }

    private ChatMessage groupInfo(String group, Set<String> members) {
        return ChatMessage.fromServer(MessageType.GROUP_INFO, "#" + group, String.join(",", members));
    }

    // ------------------------------------------------------------------ presence

    /** Tell everyone who is online: body = "alice:1,bob:0,..." */
    private void broadcastPresence() {
        Set<String> online = registry.onlineUsers();
        Set<String> everyone = new TreeSet<>(userService.allUsers());
        everyone.addAll(online);
        String body = everyone.stream()
                .map(u -> u + ":" + (online.contains(u) ? 1 : 0))
                .collect(Collectors.joining(","));
        router.broadcast(ChatMessage.fromServer(MessageType.USERS, "", body));
    }

    // ------------------------------------------------------------------ errors and closing

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("NET ERROR  {}: {}", session.getId(), exception.getMessage());
        ClientConnection connection = registry.get(session.getId());
        if (connection != null) {
            connection.closeQuietly(CloseStatus.SERVER_ERROR); // afterConnectionClosed will clean up
        }
    }

        /**
     * GRACEFUL HANDLING OF CLOSED SOCKETS: only this phone's entry is removed.
     * Other connections are not touched, and messages for this user are kept in the database
     * until they come back online.
     */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanUp(session.getId(), "code=" + status.getCode());
    }

    /**
     * DEAD-PEER DETECTION. Airplane mode or lost Wi-Fi sends no TCP FIN, so without this the server
     * would think the phone is connected for minutes. Every phone PINGs every 4 s, so a connection
     * silent for more than 9 s is dead: remove it now (count drops at once), close the socket in the background.
     */
    @Scheduled(fixedRate = 1000)
    public void closeIdleConnections() {
        long now = System.currentTimeMillis();
        for (ClientConnection connection : registry.all()) {
            if (now - connection.getLastSeen() > IDLE_TIMEOUT_MS) {
                cleanUp(connection.getId(), "idle > " + IDLE_TIMEOUT_MS + " ms");
                // closing a dead socket can block, so never do it on the scheduler thread
                CompletableFuture.runAsync(() -> connection.closeQuietly(CloseStatus.SESSION_NOT_RELIABLE));
            }
        }
    }

    /** Removes ONE connection. Safe to call twice: registry.remove returns null the second time. */
    private void cleanUp(String sessionId, String reason) {
        ClientConnection connection = registry.remove(sessionId);
        if (connection == null) {
            return; // already removed, or rejected before it was registered
        }
        metrics.recordDisconnect();
        log.info("DISCONNECT {} ({}) {} (active: {})",
                sessionId, connection.getUsername(), reason, registry.size());
        if (connection.isAuthenticated()) {
            broadcastPresence();
        }
    }
}