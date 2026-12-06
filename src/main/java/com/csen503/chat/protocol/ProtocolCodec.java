package com.csen503.chat.protocol;

import java.net.ProtocolException;

/**
 * An application-layer protocol = the rules + format used to write a ChatMessage as text.
 *
 * We have two implementations (written by Member 2):
 *   JsonCodec  -> name() = "json" -> clients connect to ws://<laptop-ip>:8080/ws/json
 *   TextCodec  -> name() = "text" -> clients connect to ws://<laptop-ip>:8080/ws/text  (custom CHT/1 protocol)
 *
 * The transport layer (ChatSocketHandler) never looks inside the text. It only calls
 * encode() before sending and decode() after receiving, so adding a third protocol
 * would only need one new class.
 */
public interface ProtocolCodec {

    /** Short name, also the last part of the WebSocket URL: "json" or "text". */
    String name();

    /** ChatMessage -> text that goes on the wire (encapsulation). */
    String encode(ChatMessage message);

    /**
     * Text from the wire -> ChatMessage (de-encapsulation).
     * Must throw ProtocolException with a clear reason if the text breaks the protocol rules.
     * @throws com.csen503.chat.protocol.ProtocolException 
     */
    ChatMessage decode(String raw) throws ProtocolException, com.csen503.chat.protocol.ProtocolException;
}