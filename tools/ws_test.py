import asyncio
import websockets

async def main():
    uri = "ws://192.168.1.4:8080/ws/json"

    async with websockets.connect(
        uri,
        compression=None,
        proxy=None
    ) as ws:
        print("Connected successfully!")

        await ws.send('{"type":"REGISTER","id":"test-1","seq":0,"from":"test_user","to":"","ts":1,"body":"pw"}')

        print("Sent REGISTER")
        response = await ws.recv()
        print("Server response:", response)

asyncio.run(main())
