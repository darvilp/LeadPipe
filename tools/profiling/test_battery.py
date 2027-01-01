"""Host tests, no device required."""

import struct
import unittest
from types import SimpleNamespace
from unittest.mock import patch

import battery


def fixture(*events):
    header = (b"*version\n3\nclock=dual\n*threads\n1\tprivate thread name\n*methods\n"
              b"0x04\torg.schabi.newpipe.Player\ttick\t()V\n"
              b"0x08\tjava.lang.String\tformat\t()V\n"
              b"0x0c\tLorg/schabi/newpipe/extractor/Parser;\tparse\t()V\n*end\n")
    return (header + struct.pack("<4sHHQH", b"SLOW", 3, 18, 0, 14)
            + b"".join(struct.pack("<HIII", t, event, cpu, i * 10000)
                       for i, (t, event, cpu) in enumerate(events)))


class BatteryTest(unittest.TestCase):
    def test_deepest_client_frame_owns_library_time_without_double_counting(self):
        trace = fixture((1, 4, 0), (1, 8, 100), (2, 12, 10), (1, 9, 600), (1, 12, 650),
                        (1, 14, 850), (1, 5, 1000), (2, 13, 2000))
        self.assertEqual(battery.hotspots(trace), [
            {"method": "org.schabi.newpipe.extractor.Parser.parse", "estimated_cpu_ms": 2.19},
            {"method": "org.schabi.newpipe.Player.tick", "estimated_cpu_ms": 0.8},
        ])

    def test_rejects_incomplete_or_wall_clock_only_trace(self):
        trace = fixture((1, 4, 0))
        for bad in (b"", trace[:-1], trace.replace(b"dual", b"wall"),
                    trace.replace(b"*threads", b"data-file-overflow=true\n*threads")):
            with self.assertRaises(ValueError):
                battery.hotspots(bad)

    @patch("battery.time.sleep")
    @patch("battery.secrets.token_hex", return_value="abc123")
    @patch("battery.subprocess.run")
    def test_wrong_session_cannot_return_previous_capture(self, run, _token, _wait):
        run.return_value.stdout = b"run-as: unknown package"
        with self.assertRaises(RuntimeError):
            battery.capture("test", 5, None)
        self.assertEqual(run.call_count, 1)
        run.side_effect = [SimpleNamespace(stdout=output) for output in (
            b"uid=123", b"data=abc123", b'{"token":"old"}',
            b'{"token":"abc123","elapsed_ms":5000,"process_cpu_ms":200}')]
        self.assertEqual(battery.capture("test", 5, None)["cpu_ms_per_minute"], 2400)
        for call in run.call_args_list:
            self.assertEqual(call.args[0][:3], ["adb", "-s", "test"])
            self.assertIn(battery.PACKAGE, call.args[0])


if __name__ == "__main__":
    unittest.main()
