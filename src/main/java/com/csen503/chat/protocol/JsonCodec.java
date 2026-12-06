package com.csen503.chat.protocol;

import org.springframework.stereotype.Component;

/**
 * PLACEHOLDER created by Member 1 so the project compiles from day one.
 * OWNER: Member 2 — replace the two method bodies with the real JSON protocol.
 */
@Component
public class JsonCodec implements ProtocolCodec {

    @Override
    public String name() {
        return "json";
    }

    @Override
    public String encode(ChatMessage message) {
        throw new UnsupportedOperationException("JSON encode not written yet (Member 2)");
    }

    @Override
    public ChatMessage decode(String raw) throws ProtocolException {
        throw new ProtocolException("JSON decode not written yet (Member 2)");
    }
}