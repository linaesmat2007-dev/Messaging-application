package com.csen503.chat.metrics;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.csen503.chat.transport.SessionRegistry;

/**
 * REAL-TIME SERVER METRICS (for monitoring and debugging).
 *
 * Counters are updated by the transport layer every time something happens:
 *   recordConnect / recordDisconnect   -> connections
 *   recordIn  / recordOut              -> messages and bytes received / sent
 *   recordDecodeError                  -> text that broke the protocol rules
 *   recordSendFailure                  -> a send to a phone failed
 *
 * Every second, sampleRates() compares the counters with the values one second ago
 * -> messages per second and bytes per second (transmission rate).
 *
 * The numbers are shown at http://<laptop-ip>:8080/api/metrics (JSON) and on dashboard.html.
 * Atomic / LongAdder counters are used because many threads update them at the same time.
 */
@Service
public class MetricsService {

    private static final Logger log = LoggerFactory.getLogger(MetricsService.class);

    private final SessionRegistry registry;
    private final Instant startedAt = Instant.now();

    private final AtomicLong totalConnections = new AtomicLong();
    private final AtomicLong totalDisconnections = new AtomicLong();
    private final AtomicLong peakConnections = new AtomicLong();
    private final AtomicLong messagesIn = new AtomicLong();
    private final AtomicLong messagesOut = new AtomicLong();
    private final AtomicLong bytesIn = new AtomicLong();
    private final AtomicLong bytesOut = new AtomicLong();
    private final AtomicLong decodeErrors = new AtomicLong();
    private final AtomicLong sendFailures = new AtomicLong();
    private final Map<String, LongAdder> messagesInByProtocol = new ConcurrentHashMap<>();

    // values from one second ago + the computed per-second rates
    private long lastMessagesIn, lastMessagesOut, lastBytesIn, lastBytesOut;
    private volatile long messagesInPerSec, messagesOutPerSec, bytesInPerSec, bytesOutPerSec;

    public MetricsService(SessionRegistry registry) {
        this.registry = registry;
    }

    public void recordConnect() {
        totalConnections.incrementAndGet();
        peakConnections.accumulateAndGet(registry.size(), Math::max);
    }

    public void recordDisconnect() {
        totalDisconnections.incrementAndGet();
    }

    public void recordIn(String protocol, int bytes) {
        messagesIn.incrementAndGet();
        bytesIn.addAndGet(bytes);
        messagesInByProtocol.computeIfAbsent(protocol, p -> new LongAdder()).increment();
    }

    public void recordOut(int bytes) {
        messagesOut.incrementAndGet();
        bytesOut.addAndGet(bytes);
    }

    public void recordDecodeError() {
        decodeErrors.incrementAndGet();
    }

    public void recordSendFailure() {
        sendFailures.incrementAndGet();
    }

    /** Runs every 1000 ms: turn counters into per-second rates. */
    @Scheduled(fixedRate = 1000)
    public synchronized void sampleRates() {
        long in = messagesIn.get(), out = messagesOut.get(), bIn = bytesIn.get(), bOut = bytesOut.get();
        messagesInPerSec = in - lastMessagesIn;
        messagesOutPerSec = out - lastMessagesOut;
        bytesInPerSec = bIn - lastBytesIn;
        bytesOutPerSec = bOut - lastBytesOut;
        lastMessagesIn = in;
        lastMessagesOut = out;
        lastBytesIn = bIn;
        lastBytesOut = bOut;
    }

    /** Runs every 30 s: one summary line in the server console. */
    @Scheduled(fixedRate = 30000)
    public void logSummary() {
        log.info("[metrics] active={} online={} in={} out={} decodeErrors={} sendFailures={}",
                registry.size(), registry.onlineUsers(), messagesIn.get(), messagesOut.get(),
                decodeErrors.get(), sendFailures.get());
    }

    /** All metrics in one map (Spring turns it into JSON for /api/metrics). */
    public Map<String, Object> snapshot() {
        Map<String, Long> byProtocol = new LinkedHashMap<>();
        messagesInByProtocol.forEach((protocol, count) -> byProtocol.put(protocol, count.sum()));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uptimeSeconds", Duration.between(startedAt, Instant.now()).toSeconds());
        m.put("activeConnections", registry.size());
        m.put("onlineUsers", registry.onlineUsers());
        m.put("peakConnections", peakConnections.get());
        m.put("totalConnections", totalConnections.get());
        m.put("totalDisconnections", totalDisconnections.get());
        m.put("messagesIn", messagesIn.get());
        m.put("messagesOut", messagesOut.get());
        m.put("messagesInByProtocol", byProtocol);
        m.put("bytesIn", bytesIn.get());
        m.put("bytesOut", bytesOut.get());
        m.put("messagesInPerSec", messagesInPerSec);
        m.put("messagesOutPerSec", messagesOutPerSec);
        m.put("bytesInPerSec", bytesInPerSec);
        m.put("bytesOutPerSec", bytesOutPerSec);
        m.put("decodeErrors", decodeErrors.get());
        m.put("sendFailures", sendFailures.get());
        return m;
    }
}