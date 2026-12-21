import unittest

from report import visible_delays


class ReplayTest(unittest.TestCase):
    def test_uses_capture_timestamps_and_dialog_tap(self):
        steps = [
            '100 tap thumbnail Rect(0, 0 - 10, 10)',
            '300 tap Play now Rect(0, 0 - 10, 10)',
            '450 410-selected-B.png',
            '850 800-clip2-phase1.png',
            '1300 1200-clip2-phase-1.png',
            '2000 tap queueButton Rect(0, 0 - 10, 10)',
        ]
        self.assertEqual((0.5, 0.9), visible_delays(steps))
        self.assertIsNone(visible_delays(steps[:4]))
