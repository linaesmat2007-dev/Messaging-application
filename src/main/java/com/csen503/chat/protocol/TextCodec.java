package com.csen503.chat.protocol;

import org.springframework.stereotype.Component;

/**
 * PLACEHOLDER created by Member 1 so the project compiles from day one.
 * OWNER: Member 2 — replace the two method bodies with the custom CHT/1 text protocol.
 */
@Component
public class TextCodec implements ProtocolCodec {

    @Override
    public String name() {
        return "text";
    }

    @Override
    public String encode(ChatMessage message) {
        throw new UnsupportedOperationException("CHT/1 encode not written yet (Member 2)");
    }

    @Override
    public ChatMessage decode(String raw) throws ProtocolException {
        throw new ProtocolException("CHT/1 decode not written yet (Member 2)");
    }
}