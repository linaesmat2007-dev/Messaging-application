package com.csen503.chat.transport;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Keeps track of every open connection. This is what makes MULTIPLE SIMULTANEOUS CLIENTS work.
 *
 * Two lookup tables:
 *   bySessionId : socket id  -> connection          (to find "who sent this?")
 *   byUser      : username   -> all their connections (a user may be logged in on 2 devices)
 *
 * ConcurrentHashMap is used because many phones connect / send / disconnect at the same time,
 * each on its own server thread. A normal HashMap could get corrupted by that.
 */
@Component
public class SessionRegistry {

    private final Map<String, ClientConnection> bySessionId = new ConcurrentHashMap<>();
    private final Map<String, Set<ClientConnection>> byUser = new ConcurrentHashMap<>();

    /** A new socket was opened (user not known yet). */
    public void add(ClientConnection connection) {
        bySessionId.put(connection.getId(), connection);
    }

    /** The connection logged in as username. */
    public void bind(String username, ClientConnection connection) {
        connection.setUsername(username);
        byUser.computeIfAbsent(username, k -> ConcurrentHashMap.newKeySet()).add(connection);
    }

    public ClientConnection get(String sessionId) {
        return bySessionId.get(sessionId);
    }

    /** Remove a closed socket. Returns the removed connection (or null if unknown). */
    public ClientConnection remove(String sessionId) {
        ClientConnection connection = bySessionId.remove(sessionId);
        if (connection != null && connection.getUsername() != null) {
            // remove this device; if the user has no devices left, remove the user entry
            byUser.computeIfPresent(connection.getUsername(), (user, set) -> {
                set.remove(connection);
                return set.isEmpty() ? null : set;
            });
        }
        return connection;
    }

    /** All open connections of one user (empty if offline). */
    public Set<ClientConnection> connectionsOf(String username) {
        return byUser.getOrDefault(username, Set.of());
    }

    /** All open connections (logged in or not). */
    public Collection<ClientConnection> all() {
        return bySessionId.values();
    }

    /** Usernames that currently have at least one open connection (sorted). */
    public Set<String> onlineUsers() {
        return new TreeSet<>(byUser.keySet());
    }

    public int size() {
        return bySessionId.size();
    }
}