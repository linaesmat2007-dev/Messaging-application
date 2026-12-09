"""
Scalability test for the chat server (Member 3).

Usage:  python3 tools/loadtest.py <server-ip> <N clients> <M messages per client>
        python3 tools/loadtest.py <server-ip> --dup      (duplicate-detection check)

Each client: REGISTER (or LOGIN if the name is taken), then sends M messages to the
next client and measures the time from sending a MSG until its ACK arrives.
"""
import asyncio
import json
import sys
import time
import uuid

import websockets

SEND_DELAY = 0.02  # seconds between a client's messages


def make_id():
    # any unique string works as a message id
    return f"{int(time.time() * 1000):x}-{uuid.uuid4().hex[:8]}"


def frame(type_, from_="", to="", body="", seq=0, id_=None):
    """Builds a JSON message with all 7 keys (the contract in the team plan)."""
    return json.dumps({
        "type": type_, "id": id_ or make_id(), "seq": seq,
        "from": from_, "to": to, "ts": int(time.time() * 1000), "body": body,
    })


async def wait_for(ws, wanted):
    """Reads messages until one of the wanted types arrives; ignores the rest."""
    while True:
        msg = json.loads(await ws.recv())
        if msg["type"] in wanted:
            return msg


async def authenticate(ws, me):
    """REGISTER; if the name is taken, LOGIN instead. Returns True on success."""
    await ws.send(frame("REGISTER", me, body="pw"))
    reply = await wait_for(ws, {"AUTH_OK", "AUTH_FAIL"})
    if reply["type"] == "AUTH_FAIL":  # most likely "username taken" -> just log in
        await ws.send(frame("LOGIN", me, body="pw"))
        reply = await wait_for(ws, {"AUTH_OK", "AUTH_FAIL"})
    if reply["type"] == "AUTH_FAIL":
        print(f"{me}: login failed: {reply['body']}")
        return False
    return True



async def run_client(i, n, m, url, all_lat, state):
    me, target = f"load_{i}", f"load_{(i + 1) % n}"
    async with websockets.connect(url, compression=None, proxy=None) as ws:
        if not await authenticate(ws, me):
            state["failed"] = True
            state["ready"] += 1
            if state["ready"] == n:
                state["go"].set()
            return

        sent, mine, done = {}, [], asyncio.Event()

        async def reader():
            async for raw in ws:
                msg = json.loads(raw)
                if msg["type"] == "ACK" and msg["id"] in sent:
                    now = time.perf_counter()
                    mine.append(now - sent[msg["id"]])
                    state["end"] = max(state["end"], now)
                    if len(mine) == m:
                        done.set()

        reader_task = asyncio.create_task(reader())

        # Wait until every client is logged in, then start together
        state["ready"] += 1
        if state["ready"] == n:
            if not state["failed"]:
                state["start"] = time.perf_counter()
            state["go"].set()

        await state["go"].wait()

        if state["failed"]:
            reader_task.cancel()
            return

        for _ in range(m):
            mid = make_id()
            sent[mid] = time.perf_counter()
            await ws.send(frame("MSG", me, target, "load test message", id_=mid))
            await asyncio.sleep(SEND_DELAY)

        try:
            await asyncio.wait_for(done.wait(), timeout=15)
        except asyncio.TimeoutError:
            print(f"{me}: only {len(mine)}/{m} ACKs arrived")

        all_lat.extend(mine)
        reader_task.cancel()




async def load_test(ip, n, m):
    url = f"ws://{ip}:8080/ws/json"
    all_lat = []
    state = {
        "ready": 0,
        "go": asyncio.Event(),
        "start": 0.0,
        "end": 0.0,
        "failed": False
    }

    await asyncio.gather(
        *(run_client(i, n, m, url, all_lat, state) for i in range(n))
    )

    if state["failed"]:
        print("Load test aborted: at least one client failed authentication.")
        return

    if not all_lat:
        print("No ACKs received.")
        return

    all_lat.sort()
    avg = sum(all_lat) / len(all_lat) * 1000
    p95 = all_lat[int(0.95 * (len(all_lat) - 1))] * 1000

    duration = state["end"] - state["start"]
    if duration <= 0:
        print("Invalid test duration. Cannot calculate throughput.")
        return

    throughput = len(all_lat) / duration

    print(f"N={n:<3} M={m:<3} acked={len(all_lat)}/{n * m}  "
          f"avg={avg:.1f} ms  p95={p95:.1f} ms  "
          f"throughput={throughput:.1f} msg/s")



async def dup_test(ip):
    """Sends the SAME message id twice: it must be stored once (same seq in both ACKs)."""
    async with websockets.connect(f"ws://{ip}:8080/ws/json", compression=None, proxy=None) as ws:
        if not await authenticate(ws, "load_0"):
            return
        mid, seqs = make_id(), []
        for _ in range(2):
            await ws.send(frame("MSG", "load_0", "load_0", "duplicate test", id_=mid))
            seqs.append((await wait_for(ws, {"ACK"}))["seq"])
        print("ACK seqs:", seqs, "-> OK, stored once" if seqs[0] == seqs[1]
              else "-> PROBLEM: stored twice!")



if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[2] == "--dup":
        asyncio.run(dup_test(sys.argv[1]))

    elif len(sys.argv) == 4:
        try:
            n = int(sys.argv[2])
            m = int(sys.argv[3])

            if n <= 0 or m <= 0:
                raise ValueError

            asyncio.run(load_test(sys.argv[1], n, m))

        except ValueError:
            print("N clients and M messages must be positive integers.")

    else:
        print(__doc__)
