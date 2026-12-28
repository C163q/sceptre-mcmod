"""Shape local TCP streams without reading or modifying the Minecraft protocol."""
import asyncio
from contextlib import contextmanager
import errno
import random
from threading import Thread
import time

JITTER = {"light": (25, 75), "heavy": (50, 200)}


class Network:
    def __init__(self, profile=None, delay_ms=0, seed=26):
        self.profile = profile
        self.delay_ms = delay_ms
        self.seed = seed
        self.random = random.Random(seed)
        self.streams = []
        self.stalls = []
        self.resume_at = 0

    def stall(self, scene):
        """Scenarios start a simultaneous pause on both clients and both directions."""
        if self.profile != "stall":
            return 0
        duration = self.random.randint(300, 500)
        self.stalls.append({"scene": scene, "ms": duration, "time": time.time_ns() // 1_000_000})
        self.resume_at = time.monotonic() + duration / 1000
        return duration

    def scheduler(self, direction):
        stats = {"direction": direction, "chunks": 0, "held": 0, "min_ms": None, "max_ms": None}
        self.streams.append(stats)
        rng = random.Random(f"{self.seed}/{len(self.streams)}")
        bounds = JITTER.get(self.profile)

        def due(now):
            delay = rng.randint(*bounds) if bounds else self.delay_ms
            stats["chunks"] += 1
            if stats["min_ms"] is None or delay < stats["min_ms"]:
                stats["min_ms"] = delay
            if stats["max_ms"] is None or delay > stats["max_ms"]:
                stats["max_ms"] = delay
            if now < self.resume_at:
                stats["held"] += 1
                return self.resume_at
            return now + delay / 1000

        return due

    def summary(self):
        return {"profile": self.profile or ("fixed" if self.delay_ms else "direct"),
                "delay_ms": self.delay_ms, "seed": self.seed, "streams": self.streams, "stalls": self.stalls}


async def forward(reader, writer, due):
    # Read ahead while the head of the queue waits. Later chunks may be due earlier,
    # but TCP delivers them in order. Bound the backlog and honour write backpressure.
    queue = asyncio.Queue(maxsize=128)

    async def receive():
        while data := await reader.read(65536):
            await queue.put((due(time.monotonic()), data))
        await queue.put(None)

    async with asyncio.TaskGroup() as group:
        group.create_task(receive())
        while entry := await queue.get():
            deadline, data = entry
            remaining = deadline - time.monotonic()
            if remaining > 0:
                await asyncio.sleep(remaining)
            writer.write(data)
            await writer.drain()
        if writer.can_write_eof():
            try:
                writer.write_eof()
            except OSError as error:
                # The other peer may already have disconnected during a simultaneous close.
                if error.errno != errno.ENOTCONN:
                    raise


@contextmanager
def client_port(port, network):
    if not network.profile and not network.delay_ms:
        yield port
        return

    async def pair(reader, writer):
        upstream = None
        try:
            remote, upstream = await asyncio.open_connection("127.0.0.1", port)
            try:
                async with asyncio.TaskGroup() as group:
                    group.create_task(forward(reader, upstream, network.scheduler("up")))
                    group.create_task(forward(remote, writer, network.scheduler("down")))
            except* ConnectionError:
                # A client may reset its connection when returning to the title screen.
                pass
        finally:
            writer.close()
            if upstream is not None:
                upstream.close()

    with asyncio.Runner() as runner:
        loop = runner.get_loop()
        server = runner.run(asyncio.start_server(pair, "127.0.0.1", 0))
        thread = Thread(target=loop.run_forever, daemon=True)
        thread.start()
        try:
            yield server.sockets[0].getsockname()[1]
        finally:
            loop.call_soon_threadsafe(loop.stop)
            thread.join()
            server.close()
