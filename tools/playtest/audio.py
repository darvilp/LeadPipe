"""Measure the generated tones on a disposable emulator's virtual output.

Input is mono 16 kHz signed 16-bit little-endian PCM. Only retain durations.
The longest gap is between detections of the same tone and includes deliberate
pauses. It is a continuity metric only for uninterrupted journeys.
"""
from array import array
from math import cos, pi, sin
import sys

RATE = 16000
WINDOW_MS = 25
COUNT = RATE * WINDOW_MS // 1000
TONES = (440, 660, 880)


def measure(stream):
    # Measure energy close to each fixture frequency and ignore broadband UI sounds.
    weights = {hz: [(cos(2*pi*hz*i/RATE), sin(2*pi*hz*i/RATE)) for i in range(COUNT)]
               for hz in TONES}
    hits = {hz: [] for hz in TONES}
    index = 0
    while len(data := stream.read(COUNT * 2)) == COUNT * 2:
        samples = array('h', data)
        if sys.byteorder != 'little':
            samples.byteswap()
        energy = sum(x*x for x in samples)
        if energy > COUNT * 4**2:
            for hz in TONES:
                re = im = 0
                for x, (c, s) in zip(samples, weights[hz]):
                    re += x*c
                    im += x*s
                if 2*(re*re+im*im) > 0.55*COUNT*energy:
                    hits[hz].append(index)
        index += 1
    return hits


def summary(hits):
    for name, (hz, windows) in zip('ABC', hits.items()):
        if windows:
            gap = max((b-a-1 for a, b in zip(windows, windows[1:])), default=0)
            yield (f'{name} ({hz} Hz) detected {len(windows)*WINDOW_MS} ms, '
                   f'longest internal gap {gap*WINDOW_MS} ms')
    if not any(hits.values()):
        yield 'No test tone detected. Output measurement inconclusive.'


if __name__ == '__main__':
    print('\n'.join(summary(measure(sys.stdin.buffer))))
