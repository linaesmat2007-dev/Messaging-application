package com.csen503.chat.protocol;

import java.nio.charset.StandardCharsets;

/** Run its main() from VS Code (Run button). Prints a table for the report. */
public class ProtocolBenchmark {
    public static void main(String[] args) throws Exception {
        int[] sizes = {10, 200, 2000};
        ProtocolCodec[] codecs = {new JsonCodec(), new TextCodec()};
        final int WARMUP = 10_000, RUNS = 100_000;
        System.out.println("codec | body | bytes/frame | encode us | decode us");
        for (ProtocolCodec c : codecs) {
            for (int size : sizes) {
                ChatMessage m = new ChatMessage();
                m.setType(MessageType.MSG); m.setId("lq3x9k-ab12cd34"); m.setSeq(42);
                m.setFrom("omar"); m.setTo("sara"); m.setTs(1700000000000L);
                m.setBody("x".repeat(size));
                for (int i = 0; i < WARMUP; i++) c.decode(c.encode(m));   // warm up the JIT
                String frame = c.encode(m);
                long t0 = System.nanoTime();
                for (int i = 0; i < RUNS; i++) c.encode(m);
                long t1 = System.nanoTime();
                for (int i = 0; i < RUNS; i++) c.decode(frame);
                long t2 = System.nanoTime();
                System.out.printf("%s | %d | %d | %.3f | %.3f%n", c.name(), size,
                        frame.getBytes(StandardCharsets.UTF_8).length,
                        (t1 - t0) / 1000.0 / RUNS, (t2 - t1) / 1000.0 / RUNS);
            }
        }
    }
}
