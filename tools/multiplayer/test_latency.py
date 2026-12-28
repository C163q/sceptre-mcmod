"""Exercise the network shaper without a Minecraft installation."""
import asyncio
import errno
import time
import unittest
from unittest.mock import patch

from latency import JITTER, Network, forward


class ScheduleTest(unittest.TestCase):
    def test_direct_and_fixed(self):
        for delay in (0, 75):
            self.assertAlmostEqual(Network(delay_ms=delay).scheduler("up")(1), 1 + delay / 1000)

    def test_jitter_repeats_within_bounds(self):
        for name, bounds in JITTER.items():
            def schedule(seed):
                due = Network(name, seed=seed).scheduler("down")
                return [round(due(0) * 1000) for _ in range(2000)]
            samples = schedule(17)
            self.assertEqual(samples, schedule(17))
            self.assertNotEqual(samples, schedule(18))
            self.assertEqual((min(samples), max(samples)), bounds)

    def test_stall_holds_both_directions_then_resumes(self):
        network = Network("stall")
        up, down = network.scheduler("up"), network.scheduler("down")
        with patch("latency.time.monotonic", return_value=2):
            duration = network.stall("continuous")
        self.assertLessEqual(300, duration)
        self.assertLessEqual(duration, 500)
        self.assertEqual(up(2.1), down(2.2))
        self.assertAlmostEqual(up(2.01), 2 + duration / 1000)
        self.assertEqual(down(2.51), 2.51)
        self.assertEqual(up(2.6), 2.6)


class StreamTest(unittest.IsolatedAsyncioTestCase):
    async def test_simultaneous_shutdown(self):
        class Closed:
            def can_write_eof(self):
                return True

            def write_eof(self):
                raise OSError(errno.ENOTCONN, "peer closed")

        reader = asyncio.StreamReader()
        reader.feed_eof()
        await forward(reader, Closed(), Network().scheduler("up"))

    async def test_earlier_deadline_cannot_overtake_or_drop_data_at_eof(self):
        reader = asyncio.StreamReader()
        reader.feed_data(b"A" * 65536 + b"B" * 65536 + b"C")
        reader.feed_eof()
        writes = []

        class Sink:
            def write(self, data):
                writes.append((time.monotonic(), data))

            async def drain(self):
                pass

            def can_write_eof(self):
                return True

            def write_eof(self):
                writes.append((time.monotonic(), None))

        end = time.monotonic() + 0.04
        deadlines = iter([end, 0, 0])
        await forward(reader, Sink(), lambda _: next(deadlines))
        self.assertEqual([d for _, d in writes], [b"A" * 65536, b"B" * 65536, b"C", None])
        self.assertGreaterEqual(writes[0][0] + .002, end)
