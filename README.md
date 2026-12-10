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
- Method: 50 PING/PONG round trips per run over one WebSocket, 3 runs per case, RTT measured on the phone's own clock.

| Position | Protocol | Avg RTT (ms) | Min | Max |
|---|---|---|---|---|
| Near | JSON | … | … | … |
| Near | CHT/1 | … | … | … |
| Far | JSON | … | … | … |
| Far | CHT/1 | … | … | … |

- Observation: …

## Team & Contributions
- Member 1 (Lina): project setup, network & transport layers, server metrics + dashboard, latency measurement.
- Member 2 (Martina): JSON and CHT/1 protocols (Java + JS), codec tests, group chat server, protocol comparison.
- Member 3 (Omneya): database, registration with hashed passwords, message storage/sync/duplicates, scalability test, report.
- Member 4 (Rokia): client app and UI, reconnect/outbox, delivery & read receipts, group vs direct comparison.