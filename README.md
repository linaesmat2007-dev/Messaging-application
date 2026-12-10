# CSEN 503 — Real-Time Chat

📄 Design document (PDF): [docs/Design_Document.pdf](docs/Design_Document.pdf)

Laptop = Spring Boot server, phones = web clients on the same Wi-Fi.

## How to run
- Requirements: JDK 17+ on the laptop (Maven comes with the wrapper); phones only need a browser.
- Windows: `.\mvnw.cmd spring-boot:run` · Mac/Linux: `./mvnw spring-boot:run` (from the project folder)
- Open the `http://<laptop-ip>:8080` address printed in the console on each phone, pick JSON or CHT/1, Register.
- Dashboard: `http://<laptop-ip>:8080/dashboard.html` · Tests: `.\mvnw.cmd test` · Load test: `python tools/loadtest.py <ip> <clients> <messages>`
- Firewall must allow Java on Private networks; fresh start = stop the server and delete `data/`.

## Project structure
| Folder | Part of the system |
|---|---|
| `src/main/java/com/csen503/chat/network/` | Network layer: prints the laptop's LAN addresses |
| `config/`, `transport/` | Transport: WebSocket endpoints, connection registry, routing, dead-peer detection |
| `protocol/` | Application layer: `ChatMessage`, `MessageType`, `JsonCodec`, `TextCodec` (CHT/1) |
| `store/` | Registration (hashed passwords) + persistent messages (H2 + JPA) |
| `group/` | Group chat |
| `metrics/` | Live server metrics (`GET /api/metrics`) |
| `src/main/resources/static/` | Web client (`index.html`, `js/`, `css/`) + `dashboard.html` |
| `src/test/`, `tools/`, `docs/` | Codec tests, load test, design PDF |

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
- Dead peers: airplane mode sends no TCP FIN, so phones PING every 4 s and the server drops any connection silent for > 9 s (`ChatSocketHandler.closeIdleConnections`) → the active-connection count falls within ~10 s.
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

## Application-Layer Protocols (Member 2)
- One message model, 16 types: REGISTER, LOGIN, AUTH_OK, AUTH_FAIL, MSG, ACK, SYNC, HISTORY_END, USERS, GROUP_CREATE, GROUP_INFO, PING, PONG, ERROR, DELIVERED, READ.
- The 7 fields, same in both protocols:

| Field | Meaning |
|---|---|
| type | one of the 16 message types |
| id | unique id made by the sender; used to drop duplicates; ACK and receipts reuse it |
| seq | number the server gives a stored MSG (1, 2, 3…); the client sends its last seq at login |
| from | sender (the server overwrites it on MSG, so nobody can pretend to be someone else) |
| to | receiver username, or `#group` |
| ts | sender's clock in ms (latency measurement) |
| body | text; password for REGISTER/LOGIN; members for GROUP_CREATE/GROUP_INFO; presence for USERS |

- Rules for both: only PING/REGISTER/LOGIN before login; every MSG answered with ACK(id, seq) once stored; names 1–20 `[A-Za-z0-9_]`.
- Protocol 1, JSON (/ws/json): one object with exactly 7 keys; no missing or extra keys; seq/ts integers, other fields strings; known type only.
  - Example: `{"type":"MSG","id":"lq3k-8f2a","seq":0,"from":"lina","to":"omar","ts":1765000000000,"body":"hi"}`
- Protocol 2, CHT/1, our own text protocol (/ws/text), modelled on HTTP/SMTP:
  - Start line "CHT/1 <TYPE>", 6 headers in fixed order (id, seq, from, to, ts, len), empty line, body.
  - len = body length → frames the body like HTTP Content-Length; detects truncated/corrupted frames.
- Encapsulation: both implement ProtocolCodec (encode/decode); same rules in Java and protocol.js; invalid frames → ERROR reply + counted as bad frames.
- A JSON phone and a CHT/1 phone can chat: the server decodes into one ChatMessage and re-encodes per receiver.
- Unit tests: round trips (emoji, empty body, body with blank lines) + 11 invalid-frame cases.
- How the two differ:

| | JSON | CHT/1 |
|---|---|---|
| Framing | JSON syntax (braces, quotes) | header lines + `len` (like Content-Length) |
| Special characters | escaped (`\"`, `\\`, `\n`) | body sent raw; `len` marks where it ends |
| Size | repeats quoted key names | short fixed headers → ~14% smaller for short messages |
| Parsing | general JSON parser | split at first empty line, check 6 headers + len |
| Interoperability | standard, any library | custom, needs our codec |

## Additional Feature 2: Group Chat (Member 2 server, Member 4 UI)
- What: create a named group (creator + at least 2 members); every member gets each group message live or after reconnecting; group chats are separate from one-to-one chats.
- GROUP_CREATE (to = #name, body = members) → stored in chat_group; creator always a member; GROUP_INFO sent to every member (again at each login).
- Main design decision: ONE stored copy per group message (to = #name), not one per member. Fan-out happens at delivery time to every device of every member, each in its own protocol; offline members get it through the normal seq sync (`to in their groups`) → each missed message exactly once.
- Only members can send to a group (others get ERROR); chats are keyed by #name, so group messages never appear in one-to-one chats.
- Known limits: members cannot be added/removed after creation; no admin or delete; group names are global; members are not checked to be registered users; no per-member "delivered" tick.

## Performance 2: JSON vs CHT/1 (Member 2)
- Method (codec benchmark): 100,000 encode/decode runs per codec after 10,000 warm-up runs; body sizes 10 / 200 / 2000 chars; median of 6 runs.

| Body (chars) | JSON bytes | CHT/1 bytes | JSON encode (µs) | CHT/1 encode (µs) | JSON decode (µs) | CHT/1 decode (µs) |
|---|---|---|---|---|---|---|
| 10 | 111 | 95 | 2.75 | 0.98 | 1.50 | 3.27 |
| 200 | 301 | 286 | 1.99 | 0.21 | 1.95 | 0.57 |
| 2000 | 2101 | 2087 | 3.79 | 0.59 | 3.22 | 0.90 |

- Method (latency): dashboard "Latency test" (50 pings per run), 3 runs per protocol, alternating JSON / CHT/1; all 50/50 pings answered in every run. Two setups: laptop browser to the server on the same laptop (localhost, no Wi-Fi), and an iPhone (iOS 16.7) to the laptop over Wi-Fi, phone kept in the same spot. One-way = RTT / 2 (estimate).

| Setup | Protocol | PING frame | Avg RTT per run (ms) | Median RTT (ms) | Median one-way (ms) | Max RTT seen (ms) |
|---|---|---|---|---|---|---|
| Laptop (localhost) | JSON | 106 bytes | 2.92, 5.62, 2.53 | 2.92 | 1.46 | 131.70 |
| Laptop (localhost) | CHT/1 | 89 bytes | 2.44, 2.36, 2.28 | 2.36 | 1.18 | 7.40 |
| iPhone (Wi-Fi) | JSON | 106 bytes | 12.22, 9.46, 9.44 | 9.46 | 4.73 | 100.00 |
| iPhone (Wi-Fi) | CHT/1 | 89 bytes | 9.22, 7.80, 9.54 | 9.22 | 4.61 | 73.00 |

- Size: for short messages (10 chars) CHT/1 frames were 95 bytes vs 111 for JSON (14% smaller); for 2000-char bodies the difference was only 0.7%, because the body dominates the frame. The real PING frame shows the same pattern (89 vs 106 bytes).
- Why: JSON repeats quoted key names and escapes special characters; CHT/1 has fixed header names, no quotes, and a len header instead of escaping.
- Speed (codec): CHT/1 encodes 3 to 9 times faster and decodes about 3.5 times faster for 200 and 2000 chars (0.57 vs 1.95 µs, 0.90 vs 3.22 µs); for 10 chars it decoded slower (3.27 vs 1.50 µs, probably JIT warm-up, not verified).
- Latency (laptop): CHT/1 had a lower median RTT (2.36 vs 2.92 ms) and was steadier; one JSON run had a 131.7 ms spike, likely a system hiccup, which is why we report medians.
- Latency (phone, Wi-Fi): medians were 9.22 ms (CHT/1) vs 9.46 ms (JSON), a 0.24 ms difference (about 2.5%); CHT/1 was lower in 2 of 3 alternating pairs. With only 3 runs this is too small to call a real difference.
- Wi-Fi adds about 6 to 7 ms to a round trip compared with localhost, and Wi-Fi spikes (max 37 to 100 ms) are far larger than any protocol difference.
- Conclusion: codec differences are microseconds, while one round trip is about 9 ms over Wi-Fi, so the protocol choice barely affects delivery time. The main benefit of CHT/1 is smaller frames (about 14% for short messages), not speed.

## Additional Feature 1: User Registration & Persistent Storage (Member 3)
- H2 file database (./data/chatdb) via Spring Data JPA; tables chat_user, chat_message, chat_group.
- Passwords never stored: random 16-byte salt + SHA-256(salt + password); compared with MessageDigest.isEqual.
- Login required before chatting; usernames unique (checked in code + primary key in the database); empty passwords rejected.
- Full history on any device: LOGIN with seq 0 returns every message the user sent, received, or got in a group.
- Main design decision: the database's auto-increment key IS the message seq, so "everything after my last seq" gives offline sync, and a new device (last seq 0) gets the full history.
- Known limits: SHA-256 is fast (bcrypt/Argon2 would resist guessing better); plain ws:// without TLS, so the password crosses the Wi-Fi unencrypted; the page keeps the password in memory to log in again after a reconnect; one embedded database, no replication, no password reset.

## Reliability: No Loss, No Duplicates, Offline Sync (Member 3 server, Member 4 client)
- seq = database identity column (1, 2, 3…); the server ACKs only after the message is stored.
- No loss: the client keeps messages in an outbox (saved in localStorage) until the ACK and re-sends after reconnecting; offline receivers get stored messages at their next login.
- No duplicates: unique msgId (checked in a synchronized save + database unique constraint); the client also ignores ids it has already shown.
- Offline sync: LOGIN carries the client's last seq → the server sends every newer message, then HISTORY_END.

## Performance 3: Scalability (Member 3)
- Method: tools/loadtest.py run on the server laptop itself (no Wi-Fi in the path, so this measures the server, not the network); N simulated clients each log in and send 20 messages (20 ms apart) to the next client over the JSON protocol; we measure the time from sending each MSG until its ACK and the total throughput.

| Clients (N) | Messages ACKed | Avg ACK (ms) | 95th pct (ms) | Throughput (msg/s) |
|---|---|---|---|---|
| 1 | 20/20 | 20.8 | 93.7 | 33.2 |
| 2 | 40/40 | 11.0 | 16.0 | 66.6 |
| 4 | 80/80 | 20.8 | 58.0 | 163.7 |
| 8 | 160/160 | 15.4 | 36.5 | 314.2 |
| 16 | 320/320 | 10.7 | 19.6 | 650.6 |
| 32 | 640/640 | 27.9 | 73.0 | 1242.9 |

- Duplicate test: the same message id sent twice → both ACKs returned seq 1267 → stored once.
- Observation: throughput grew in proportion to the number of clients (33 → 1243 msg/s, about 33–41 msg/s per client at every N), so the server kept up with all 32 clients; the limit was the test's own sending rate, not the server.
- Average ACK time stayed between 11 and 28 ms at every load, with the highest value at 32 clients (27.9 ms avg, 73 ms p95): more clients mean more saves waiting their turn, but the effect is small at this scale.
- The N = 1 run had a high p95 (93.7 ms), most likely because it was the first run after the server started (warm-up), not because of load.
- Reliability under load: every message was ACKed (0 lost out of 1260) and the re-sent id was stored only once.

### Additional run: iPhone client to Mac server

- Method: `tools/loadtest.py` ran on an iPhone in iSH against the server on a Mac over the local network. Each simulated client sent 20 messages. The script measured send-to-ACK latency and aggregate throughput.

| Clients | Messages ACKed | Avg ACK (ms) | p95 ACK (ms) | Throughput (msg/s) |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 20/20 | 25.2 | 44.1 | 35.8 |
| 2 | 40/40 | 16.4 | 29.7 | 83.1 |
| 4 | 80/80 | 22.6 | 42.3 | 124.5 |
| 8 | 160/160 | 37.3 | 84.3 | 173.5 |
| 16 | 320/320 | 50.5 | 73.2 | 190.3 |
| 32 | 640/640 | 124.0 | 150.4 | 198.1 |

- Observation: Throughput increased from 35.8 msg/s at 1 client to 198.1 msg/s at 32 clients. From 16 to 32 clients, throughput gained 4.1% while average ACK latency rose from 50.5 ms to 124.0 ms. Synchronized database writes may contribute to the slowdown, although the benchmark did not time the database writes separately.
- Reliability: All 1,260 messages were acknowledged across the six runs. In the separate duplicate test, both sends of the same message ID returned sequence `1261`, indicating reuse of the original stored record.
- [Dashboard showing 32 active connections](docs/scalability-32-clients.png)

## Client & User Interface (Member 4)
- Single-page web app served by the server: nothing to install on phones.
- Screens: login/register with protocol picker (JSON / CHT/1), contacts (online dots) and groups, one chat log per person or group, group creation.
- Safe rendering with textContent (no HTML injection); ids without crypto.randomUUID (not available on plain http).
- Auto-reconnect: back-off 1 s → 2 s → 4 s → max 5 s; reconnect on the browser's "online" event; PING every 4 s, connection treated as lost after 10 s of silence.
- Client reliability: outbox until ACK, re-send after reconnect, duplicates ignored by id, lastSeq sent at login.
- Messages are sent exactly as typed: multi-line box (Shift+Enter on a laptop), no trimming, shown with pre-wrap.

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
- Why: the direct run's max of 1676 ms suggests a hidden (background) tab delaying some messages, which the browser throttles. The setup was not controlled, so this run does not show a real group-vs-direct difference; a group message actually needs more server work (a membership lookup and one send per member device).


## Team & Contributions
- Member 1 (Lina): project setup, network & transport layers, server metrics + dashboard, latency measurement.
- Member 2 (Martina): JSON and CHT/1 protocols (Java + JS), codec tests, group chat server, protocol comparison.
- Member 3 (Omneya): database, registration with hashed passwords, message storage/sync/duplicates, scalability test, report.
- Member 4 (Rokia): client app and UI, reconnect/outbox, delivery & read receipts, group vs direct comparison.