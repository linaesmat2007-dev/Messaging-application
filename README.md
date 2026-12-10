# CSEN 503 — Real-Time Chat

Laptop = Spring Boot server, phones = web clients on the same Wi-Fi.

## How to run
- Windows: `.\mvnw.cmd spring-boot:run`
- Mac/Linux: `./mvnw spring-boot:run`
- Open the address printed in the console on each phone.

## Architecture (Member 1)
- One laptop runs a Spring Boot server (Tomcat, port 8080); phones open the web app from it on the same Wi-Fi/hotspot.
- Packages by layer: network/, config/ + transport/, protocol/, store/, group/, metrics/; client in static/.
- Shared contract: ChatMessage (type, id, seq, from, to, ts, body) + MessageType + ProtocolCodec interface.

## Network & Link Layer (Member 1)
- Laptop and phones on the same Wi-Fi / hotspot (802.11); private IPv4 addresses from DHCP.
- Server binds 0.0.0.0:8080 (all interfaces) and prints every LAN IPv4 address at start-up.
- Firewall must allow Java on the Private network; campus Wi-Fi with client isolation → phone hotspot.

## Transport Layer (Member 1)
- TCP via WebSocket: HTTP Upgrade handshake (101 Switching Protocols), then a persistent full-duplex connection → the server pushes messages instantly.
- Two endpoints, one per protocol: /ws/json and /ws/text; the URL selects the codec, the transport code is protocol-agnostic.
- Simultaneous clients: one session per phone in a thread-safe SessionRegistry (ConcurrentHashMap); several devices per user.
- Thread-safe sending with ConcurrentWebSocketSessionDecorator (5 s / 512 KB limits).
- Graceful close: afterConnectionClosed removes only that session; every send is in try/catch.
- On top of TCP: ACK(id, seq) after storing, duplicate detection by id, offline sync by last seq on login.

## Server Metrics (Member 1)
- Counts connections, messages and bytes in/out, messages per protocol, bad frames, send failures (atomic counters).
- Per-second rates recomputed every second (@Scheduled).
- GET /api/metrics (JSON) + live dashboard.html (refresh every 1 s, connection and latency tests).

## Performance 1: Latency, near vs far from the router (Member 1)
- Method: iPhone on the same Wi-Fi as the laptop server; dashboard latency test = 50 PING/PONG round trips per run over one WebSocket; 3 runs per case; RTT measured on the phone's own clock.

| Position | Protocol | Avg RTT (ms) | Min (ms) | Max (ms) |
|---|---|---|---|---|
| Near router | JSON | 7.27 | 3 | 42 |
| Near router | CHT/1 | 6.89 | 3 | 35 |
| Far (≈8 m, another room) | JSON | 7.88 | 4 | 69 |
| Far (≈8 m, another room) | CHT/1 | 9.68 | 3 | 156 |

- Observation: moving away from the router raised the average RTT from 7.1 ms to 8.8 ms (about +24%), while the minimum stayed at 3–4 ms in both positions.
- The big difference is in the spikes: the worst round trip grew from 35–42 ms near the router to 69–156 ms far away.
- Why: a weaker signal makes the Wi-Fi link layer retransmit frames and drop to a lower data rate, so most messages are still fast but some are delayed a lot.
- Baseline: with the browser on the server laptop itself (no Wi-Fi in the path), the average RTT was 1.3–3.6 ms, so Wi-Fi adds about 4–5 ms per round trip.

## Client & User Interface (Member 4)
- Single-page web app served by the server: nothing to install on phones.
- Screens: login/register with protocol picker (JSON / CHT/1), contacts (online dots) and groups, one chat log per person or group, group creation.
- Safe rendering with textContent (no HTML injection); ids without crypto.randomUUID (not available on plain http).
- Auto-reconnect: back-off 1 s → 2 s → 4 s → max 5 s; reconnect on the browser's "online" event; PING every 4 s, connection treated as lost after 10 s of silence.
- Client reliability: outbox until ACK, re-send after reconnect, duplicates ignored by id, lastSeq sent at login.

## Extra: Delivery and Read Receipts (Member 4)
- Direct chats: ⏳ pending → ✓ delivered (receiver's phone got it) → ✓✓ read (receiver opened the chat).
- Receipts are DELIVERED / READ messages; the server stores the level (0/1/2), only ever raises it, and forwards it to the sender.
- Stored in the database → ticks survive logouts, restarts and new devices (resent at login).
- Groups: no per-member receipts; ✓ means the server stored the message.

## Performance 4: Group vs Direct Delivery (additional-functionality comparison, Member 4)
- Method: two tabs on the same laptop (one clock); 30 direct + 30 group messages (group of 4); delay = receive time − msg.ts.

| Type | Avg (ms) | Min | Max |
|---|---|---|---|
| Direct | 365.2 | 45 | 1676 |
| Group (4 members) | 64.7 | 18 | 322 |


- Observation: group messages took 64.7 ms on average vs 365.2 ms for direct messages (300.5 ms / 82.3% faster).
- Why: the server sends a direct message once, but a group message once per member (fan-out to 4 devices), each encoded with that member's protocol.
- Trade-off: the extra fan-out work is not noticeable to users, so group chat costs little in speed.


## Team & Contributions
- Member 1 (Lina): project setup, network & transport layers, server metrics + dashboard, latency measurement.
- Member 2 (Martina): JSON and CHT/1 protocols (Java + JS), codec tests, group chat server, protocol comparison.
- Member 3 (Omneya): database, registration with hashed passwords, message storage/sync/duplicates, scalability test, report.
- Member 4 (Rokia): client app and UI, reconnect/outbox, delivery & read receipts, group vs direct comparison.