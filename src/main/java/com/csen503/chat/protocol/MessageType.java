package com.csen503.chat.protocol;

/**
 * Every message on the wire has exactly one of these types.
 * This list is the "vocabulary" of our application layer. Both protocols (JSON and CHT/1)
 * use the same types; they only differ in how the message is written as text.
 *
 * Client -> Server:
 *   REGISTER      create an account        (from = username, body = password, seq = last seq the client has)
 *   LOGIN         log in                   (from = username, body = password, seq = last seq the client has)
 *   MSG           a chat message           (id = unique id, to = user or "#group", body = text)
 *   SYNC          "send me everything after seq X" (seq = X)
 *   GROUP_CREATE  create a group           (to = "#groupName", body = "user1,user2,...")
 *   PING          latency probe / keep-alive (allowed before login)
 *   DELIVERED     "my device received message <id>" (id = original message id, to = original sender)
 *   READ          "I opened and saw message <id>"   (id = original message id, to = original sender)
 *
 * Server -> Client:
 *   AUTH_OK / AUTH_FAIL   result of REGISTER / LOGIN
 *   MSG                   a chat message delivered to you (has a seq)
 *   ACK                   "I stored your message"  (id = your message id, seq = its new seq)
 *   HISTORY_END           end of the offline-sync batch
 *   USERS                 presence list, body = "alice:1,bob:0"  (1 = online, 0 = offline)
 *   GROUP_INFO            a group you belong to, to = "#groupName", body = "user1,user2,..."
 *   PONG                  answer to PING (same id and ts as the PING)
 *   DELIVERED / READ      receipt forwarded to the original sender (from = recipient)
 *   ERROR                 something was wrong, body = reason
 */
public enum MessageType {
    REGISTER, LOGIN, AUTH_OK, AUTH_FAIL,
    MSG, ACK, SYNC, HISTORY_END,
    USERS, GROUP_CREATE, GROUP_INFO,
    PING, PONG, ERROR,
    DELIVERED, READ
}