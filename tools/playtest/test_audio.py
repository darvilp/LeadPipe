import io
import math
import unittest
from array import array

from audio import RATE, measure, summary


class ToneTest(unittest.TestCase):
    def test_silence_is_not_a_continuity_pass(self):
        self.assertIn("inconclusive", next(summary(measure(io.BytesIO(bytes(RATE))))))

    def test_tones_and_half_second_dropout(self):
        def tone(freq):
            return array('h', (int(200 * math.sin(2 * math.pi * freq * i / RATE))
                               for i in range(RATE))).tobytes()

        samples = tone(440) + bytes(RATE) + tone(440) + tone(660) + tone(880)
        hits = measure(io.BytesIO(samples))
        self.assertEqual([80, 40, 40], [len(samples) for samples in hits.values()])
        self.assertIn('500 ms', next(summary(hits)))
