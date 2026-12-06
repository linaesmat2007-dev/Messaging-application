package com.csen503.chat.transport;

import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.csen503.chat.group.GroupService;
import com.csen503.chat.protocol.ChatMessage;

/**
 * Decides WHO receives a message and pushes it to them.
 *
 *  to = "omar"     -> every device of omar + the sender's OTHER devices
 *  to = "#friends" -> every device of every member of the group "friends" (except the sending device)
 *
 * Offline users are simply skipped here: their messages are already stored in the database,
 * and they receive them through offline sync when they log in again.
 */
@Component
public class MessageRouter {

    private final SessionRegistry registry;
    private final GroupService groupService;

    public MessageRouter(SessionRegistry registry, GroupService groupService) {
        this.registry = registry;
        this.groupService = groupService;
    }

    /** Push a stored chat message to everyone who should see it, except the device that sent it. */
    public void deliver(ChatMessage message, ClientConnection origin) {
        for (String user : recipientsOf(message)) {
            for (ClientConnection connection : registry.connectionsOf(user)) {
                if (connection != origin) {
                    connection.send(message); // send() never throws, so one bad phone cannot stop the loop
                }
            }
        }
    }

    /** Send to every device of one user. */
    public void sendToUser(String username, ChatMessage message) {
        for (ClientConnection connection : registry.connectionsOf(username)) {
            connection.send(message);
        }
    }

    /** Send to every logged-in connection (used for the online/offline list). */
    public void broadcast(ChatMessage message) {
        for (ClientConnection connection : registry.all()) {
            if (connection.isAuthenticated()) {
                connection.send(message);
            }
        }
    }

    private Set<String> recipientsOf(ChatMessage message) {
        String to = message.getTo();
        if (to.startsWith("#")) {
            return groupService.membersOf(to.substring(1));
        }
        Set<String> users = new HashSet<>();
        users.add(to);
        users.add(message.getFrom()); // the sender's other devices stay in sync too
        return users;
    }
}