package com.csen503.chat.protocol;

// Spring Boot 4.x uses Jackson 3, whose packages start with "tools.jackson".
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Protocol 1: JSON. One ChatMessage <-> one JSON object with exactly 7 keys. */
@Component
public class JsonCodec implements ProtocolCodec {

    // The only keys allowed in a frame (rule: no missing keys, no unknown keys)
    private static final Set<String> KEYS = Set.of("type", "id", "seq", "from", "to", "ts", "body");
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String name() { return "json"; }

    @Override
    public String encode(ChatMessage m) {
        ObjectNode o = mapper.createObjectNode();
        o.put("type", m.getType().name());
        o.put("id", m.getId());
        o.put("seq", m.getSeq());
        o.put("from", m.getFrom());
        o.put("to", m.getTo());
        o.put("ts", m.getTs());
        o.put("body", m.getBody());
        return o.toString();
    }

    @Override
    public ChatMessage decode(String text) throws ProtocolException {
        JsonNode n;
        try {
            n = mapper.readTree(text);               // Rule 1: must be syntactically valid JSON
        } catch (Exception e) {
            throw new ProtocolException("not valid JSON");
        }
        if (n == null || !n.isObject())              // Rule 2: top level must be an object
            throw new ProtocolException("JSON must be an object");

        for (String k : KEYS)                        // Rule 3: every key must be present
            if (!n.has(k)) throw new ProtocolException("missing key: " + k);
        // Rule 4: no unknown keys. All 7 required keys are present, so any extra key
        // makes the object bigger than 7.
        if (n.size() != KEYS.size())
            throw new ProtocolException("unknown key: object must have exactly " + KEYS.size() + " keys");

        MessageType type;
        String typeName = requireString(n, "type");  // Rule 5: type must be a string...
        try {
            type = MessageType.valueOf(typeName);    // ...and a known MessageType
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("unknown type: " + typeName);
        }

        ChatMessage m = new ChatMessage();
        m.setType(type);
        m.setId(requireString(n, "id"));             // Rule 6: id/from/to/body must be strings
        m.setFrom(requireString(n, "from"));
        m.setTo(requireString(n, "to"));
        m.setBody(requireString(n, "body"));
        m.setSeq(requireLong(n, "seq"));             // Rule 7: seq/ts must be integers
        m.setTs(requireLong(n, "ts"));
        return m;
    }

    private static String requireString(JsonNode n, String key) throws ProtocolException {
        JsonNode v = n.get(key);
        if (!v.isString()) throw new ProtocolException(key + " must be a string");
        return v.stringValue();
    }

    private static long requireLong(JsonNode n, String key) throws ProtocolException {
        JsonNode v = n.get(key);
        // isIntegralNumber rejects 1.5 and "12"; canConvertToLong rejects huge numbers
        if (!v.isIntegralNumber() || !v.canConvertToLong())
            throw new ProtocolException(key + " must be an integer");
        return v.longValue();
    }
}
