package com.csen503.chat.protocol;

import org.springframework.stereotype.Component;

/**
 * Protocol 2: CHT/1, our own text protocol (modelled on HTTP/SMTP).
 *
 *   CHT/1 <TYPE>\n
 *   id: ..\n seq: ..\n from: ..\n to: ..\n ts: ..\n len: ..\n
 *   \n
 *   <body>
 * len = body.length() frames the body (like HTTP Content-Length).
 */
@Component
public class TextCodec implements ProtocolCodec {

    private static final String VERSION = "CHT/1 ";
    // Header names, in the exact order they must appear
    private static final String[] HEADERS = {"id", "seq", "from", "to", "ts", "len"};

    @Override
    public String name() { return "text"; }

    @Override
    public String encode(ChatMessage m) {
        // Header values are single lines: a newline would break the framing
        noNewline("id", m.getId());
        noNewline("from", m.getFrom());
        noNewline("to", m.getTo());
        String body = m.getBody();
        return VERSION + m.getType().name() + "\n"
                + "id: " + m.getId() + "\n"
                + "seq: " + m.getSeq() + "\n"
                + "from: " + m.getFrom() + "\n"
                + "to: " + m.getTo() + "\n"
                + "ts: " + m.getTs() + "\n"
                + "len: " + body.length() + "\n"
                + "\n"
                + body;
    }

    @Override
    public ChatMessage decode(String text) throws ProtocolException {
        // Rule 1: header and body are separated by the FIRST empty line.
        // (A body may itself contain "\n\n", so we only split once.)
        int cut = text.indexOf("\n\n");
        if (cut < 0) throw new ProtocolException("no empty line between headers and body");
        String head = text.substring(0, cut);
        String body = text.substring(cut + 2);

        String[] lines = head.split("\n", -1);
        // Rule 2: start line + exactly 6 header lines
        if (lines.length != 1 + HEADERS.length)
            throw new ProtocolException("expected " + HEADERS.length + " headers but found " + (lines.length - 1));

        // Rule 3: start line must be "CHT/1 <TYPE>"
        if (!lines[0].startsWith(VERSION))
            throw new ProtocolException("bad start line (expected version CHT/1): " + lines[0]);
        MessageType type;
        try {
            type = MessageType.valueOf(lines[0].substring(VERSION.length()));
        } catch (IllegalArgumentException e) {
            throw new ProtocolException("unknown type: " + lines[0].substring(VERSION.length()));
        }

        // Rule 4: headers in fixed order "name: value"
        String[] v = new String[HEADERS.length];
        for (int i = 0; i < HEADERS.length; i++) {
            String prefix = HEADERS[i] + ": ";
            String line = lines[i + 1];
            if (!line.startsWith(prefix))
                throw new ProtocolException("expected header '" + HEADERS[i] + "' on line " + (i + 2));
            v[i] = line.substring(prefix.length());
        }

        // Rule 5: seq, ts, len must be numbers
        long seq = number("seq", v[1]);
        long ts = number("ts", v[4]);
        long len = number("len", v[5]);

        // Rule 6: len must match the body (detects truncated/corrupted frames)
        if (len != body.length())
            throw new ProtocolException("len says " + len + " but body has " + body.length() + " chars");

        ChatMessage m = new ChatMessage();
        m.setType(type);
        m.setId(v[0]);
        m.setSeq(seq);
        m.setFrom(v[2]);
        m.setTo(v[3]);
        m.setTs(ts);
        m.setBody(body);
        return m;
    }

    private static long number(String name, String s) throws ProtocolException {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new ProtocolException(name + " must be a number but was '" + s + "'");
        }
    }

    private static void noNewline(String name, String value) {
        if (value != null && value.indexOf('\n') >= 0)
            // encode() cannot throw a checked exception, and this is a programming error
            // (the server generates ids and restricts usernames), so use IllegalArgumentException.
            throw new IllegalArgumentException(name + " must not contain a newline");
    }
}
