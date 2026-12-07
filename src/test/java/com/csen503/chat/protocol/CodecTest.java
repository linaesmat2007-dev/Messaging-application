package com.csen503.chat.protocol;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CodecTest {

    private final List<ProtocolCodec> codecs = List.of(new JsonCodec(), new TextCodec());

    private ChatMessage msg(String body) {
        ChatMessage m = new ChatMessage();
        m.setType(MessageType.MSG);
        m.setId("abc-123");
        m.setSeq(7);
        m.setFrom("omar");
        m.setTo("sara");
        m.setTs(1700000000000L);
        m.setBody(body);
        return m;
    }

    private void assertSame(ChatMessage a, ChatMessage b) {
        assertEquals(a.getType(), b.getType());
        assertEquals(a.getId(), b.getId());
        assertEquals(a.getSeq(), b.getSeq());
        assertEquals(a.getFrom(), b.getFrom());
        assertEquals(a.getTo(), b.getTo());
        assertEquals(a.getTs(), b.getTs());
        assertEquals(a.getBody(), b.getBody());
    }

    // ---------- round trips ----------
    @Test void roundTripSpecialBodies() throws Exception {
        String[] bodies = {"hello", "", "مرحبا بالعالم", "hi 😀🐼", "line1\n\nline2", "quote \" and \\ slash"};
        for (ProtocolCodec c : codecs)
            for (String b : bodies) {
                ChatMessage m = msg(b);
                assertSame(m, c.decode(c.encode(m)));
            }
    }

    // ---------- rejected input: CHT/1 ----------
    private final TextCodec t = new TextCodec();
    private final String good = new TextCodec().encode(msg("hello"));

    @Test void textWrongVersion() { assertThrows(ProtocolException.class, () -> t.decode(good.replace("CHT/1", "CHT/2"))); }
    @Test void textUnknownType() { assertThrows(ProtocolException.class, () -> t.decode(good.replace("MSG", "BANANA"))); }
    @Test void textMissingHeader() { assertThrows(ProtocolException.class, () -> t.decode(good.replace("from: omar\n", ""))); }
    @Test void textWrongLen() { assertThrows(ProtocolException.class, () -> t.decode(good.replace("len: 5", "len: 9"))); }
    @Test void textNonNumericSeq() { assertThrows(ProtocolException.class, () -> t.decode(good.replace("seq: 7", "seq: x"))); }

    // ---------- rejected input: JSON ----------
    private final JsonCodec j = new JsonCodec();
    private final String goodJson = j.encode(msg("hello"));

    @Test void jsonInvalid() { assertThrows(ProtocolException.class, () -> j.decode("{not json")); }
    @Test void jsonNotObject() { assertThrows(ProtocolException.class, () -> j.decode("[1,2]")); }
    @Test void jsonMissingKey() { assertThrows(ProtocolException.class, () -> j.decode(goodJson.replace("\"id\":\"abc-123\",", ""))); }
    @Test void jsonExtraKey() { assertThrows(ProtocolException.class, () -> j.decode(goodJson.replace("}", ",\"extra\":1}"))); }
    @Test void jsonUnknownType() { assertThrows(ProtocolException.class, () -> j.decode(goodJson.replace("MSG", "BANANA"))); }
    @Test void jsonSeqNotInteger() { assertThrows(ProtocolException.class, () -> j.decode(goodJson.replace("\"seq\":7", "\"seq\":\"7\""))); }
}
