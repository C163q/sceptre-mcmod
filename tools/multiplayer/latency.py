"""Delay complete local TCP byte streams without modifying the Minecraft protocol."""
import asyncio
from contextlib import contextmanager
from threading import Thread


async def forward(reader, writer, delay):
    # Schedule writes independently. Sleeping after each read would cap the throughput.
    loop = asyncio.get_running_loop()
    while data := await reader.read(65536):
        loop.call_later(delay, writer.write, data)
    await asyncio.sleep(delay)


@contextmanager
def client_port(port, delay_ms):
    if not delay_ms:
        yield port
        return

    async def pair(reader, writer):
        remote, upstream = await asyncio.open_connection("127.0.0.1", port)
        tasks = [asyncio.create_task(forward(reader, upstream, delay_ms / 1000)),
                 asyncio.create_task(forward(remote, writer, delay_ms / 1000))]
        try:
            await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
        finally:
            for task in tasks:
                task.cancel()
            await asyncio.gather(*tasks, return_exceptions=True)
            writer.close()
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
